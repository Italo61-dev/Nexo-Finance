package com.nexofinance.backend.domain.transaction;

import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.card.InvoiceService;
import com.nexofinance.backend.domain.transaction.dto.RecurringTransactionRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.RecurringTransactionResponseDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionRequestDTO;
import com.nexofinance.backend.domain.transaction.exception.RecurringTransactionNotFoundException;
import com.nexofinance.backend.domain.user.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * Lançamentos que se repetem todo mês (#125).
 *
 * <p>Cada mês vira um lançamento comum a pagar, criado com as mesmas regras de um lançamento
 * (teto do mês, fatura do cartão, alertas). As ocorrências são criadas aos poucos, só até o mês
 * seguinte ao atual, quando a pessoa usa o app ({@link #prepareForUser}). Um mês já criado nunca é
 * criado de novo, então uma ocorrência excluída continua excluída.</p>
 *
 * <p>As que contam para o mês anterior (#168, #178) são criadas um mês além: a que conta para o mês
 * seguinte só cai no outro.</p>
 */
@Slf4j
@Service
public class RecurringTransactionService {

    private final RecurringTransactionRepository recurringRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionService transactionService;
    private final InvoiceService invoiceService;
    private final TransactionTemplate isolatedTransaction;

    public RecurringTransactionService(RecurringTransactionRepository recurringRepository,
                                       TransactionRepository transactionRepository,
                                       TransactionService transactionService,
                                       InvoiceService invoiceService,
                                       PlatformTransactionManager transactionManager) {
        this.recurringRepository = recurringRepository;
        this.transactionRepository = transactionRepository;
        this.transactionService = transactionService;
        this.invoiceService = invoiceService;
        this.isolatedTransaction = new TransactionTemplate(transactionManager);
        this.isolatedTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public List<RecurringTransactionResponseDTO> list(Long userId) {
        LocalDate today = today();
        return recurringRepository.findByUserIdAndActiveTrueOrderByDayOfMonthAscDescriptionAsc(userId).stream()
                .map(r -> RecurringTransactionResponseDTO.from(r, nextDate(r, today)))
                .toList();
    }

    @Transactional
    public RecurringTransactionResponseDTO create(RecurringTransactionRequestDTO request, User user) {
        TransactionService.RecurringLinks links = transactionService.resolveRecurringLinks(request.type(), request.categoryId(),
                request.subcategoryId(), request.financialAccountId(), request.paymentMethod(), user.getId(), null);
        YearMonth current = YearMonth.from(today());
        String start = request.startMonth() != null && !request.startMonth().isBlank() ? request.startMonth() : current.toString();
        if (YearMonth.parse(start).isBefore(current)) {
            throw new IllegalArgumentException("A repetição começa no mês atual ou depois.");
        }
        String end = blankToNull(request.endMonth());
        validateEnd(start, end);

        RecurringTransaction recurring = recurringRepository.saveAndFlush(RecurringTransaction.builder()
                .user(user)
                .type(request.type())
                .description(normalize(request.description()))
                .amount(request.amount().setScale(2, RoundingMode.HALF_UP))
                .category(links.category())
                .subcategory(links.subcategory())
                .financialAccount(links.account())
                .paymentMethod(links.paymentMethod())
                .dayOfMonth(request.dayOfMonth())
                .startMonth(start)
                .endMonth(end)
                .countsForPreviousMonth(countsForPreviousMonth(request, links))
                .planned(planned(request, links))
                .build());
        generate(recurring);
        log.info("Repetição ID {} criada pelo usuário {} a partir de {}", recurring.getId(), user.getId(), start);
        return RecurringTransactionResponseDTO.from(recurring, nextDate(recurring, today()));
    }

    /** Editar vale das próximas ocorrências a pagar em diante; as pagas e as editadas à mão ficam como estão. */
    @Transactional
    public RecurringTransactionResponseDTO update(Long id, RecurringTransactionRequestDTO request, Long userId) {
        RecurringTransaction recurring = lockOwned(id, userId);
        TransactionService.RecurringLinks links = transactionService.resolveRecurringLinks(request.type(), request.categoryId(),
                request.subcategoryId(), request.financialAccountId(), request.paymentMethod(), userId, recurring);
        String end = blankToNull(request.endMonth());
        validateEnd(recurring.getStartMonth(), end);
        YearMonth current = YearMonth.from(today());
        if (end != null && YearMonth.parse(end).isBefore(current)) {
            throw new IllegalArgumentException("O último mês não pode ser antes do mês atual. Para parar agora, encerre a repetição.");
        }

        recurring.setType(request.type());
        recurring.setDescription(normalize(request.description()));
        recurring.setAmount(request.amount().setScale(2, RoundingMode.HALF_UP));
        recurring.setCategory(links.category());
        recurring.setSubcategory(links.subcategory());
        recurring.setFinancialAccount(links.account());
        recurring.setPaymentMethod(links.paymentMethod());
        recurring.setDayOfMonth(request.dayOfMonth());
        recurring.setEndMonth(end);
        recurring.setCountsForPreviousMonth(countsForPreviousMonth(request, links));
        recurring.setPlanned(planned(request, links));
        recurringRepository.saveAndFlush(recurring);

        LocalDate today = today();
        for (Long occurrenceId : transactionRepository.findRecurringToSync(recurring.getId(), current.toString())) {
            YearMonth month = YearMonth.parse(transactionRepository.findRecurrenceMonth(occurrenceId));
            if (end != null && month.isAfter(YearMonth.parse(end))) {
                transactionService.cancelTransaction(occurrenceId, userId);
            } else {
                // Planejar ou deixar de planejar só muda os meses que ainda não aconteceram (#187)
                Boolean planned = recurring.dateIn(month).isAfter(today) ? recurring.isPlanned() : null;
                transactionService.updateRecurringOccurrence(occurrenceId, occurrenceRequest(recurring, month, planned), userId);
            }
        }
        generate(recurring);
        log.info("Repetição ID {} atualizada pelo usuário {}", id, userId);
        return RecurringTransactionResponseDTO.from(recurring, nextDate(recurring, today()));
    }

    /** Encerrar para a repetição e exclui as ocorrências que ainda iam acontecer e não foram pagas. */
    @Transactional
    public void end(Long id, Long userId) {
        RecurringTransaction recurring = lockOwned(id, userId);
        if (!recurring.isActive()) return;
        recurring.setActive(false);
        recurringRepository.saveAndFlush(recurring);
        for (Long occurrenceId : transactionRepository.findRecurringPendingFrom(recurring.getId(), today())) {
            transactionService.cancelTransaction(occurrenceId, userId);
        }
        log.info("Repetição ID {} encerrada pelo usuário {}", id, userId);
    }

    /**
     * Cria as ocorrências que faltam até o mês seguinte ao atual. Cada repetição roda na sua própria
     * transação: se uma falhar (ex.: a categoria foi arquivada), as outras seguem e ela tenta de novo depois.
     */
    public void prepareForUser(Long userId) {
        try {
            transactionService.releaseExpiredPlans(userId);
        } catch (RuntimeException ex) {
            log.warn("Não foi possível liberar os gastos planejados do usuário {}: {}", userId, ex.getMessage());
        }
        YearMonth horizon = horizon();
        for (Long id : recurringRepository.findDueIds(userId, horizon.toString(), horizon.plusMonths(1).toString())) {
            try {
                isolatedTransaction.executeWithoutResult(status -> recurringRepository.findForUpdate(id)
                        .filter(RecurringTransaction::isActive)
                        .ifPresent(this::generate));
            } catch (RuntimeException ex) {
                log.warn("Não foi possível criar as ocorrências da repetição ID {}: {}", id, ex.getMessage());
            }
        }
    }

    private void generate(RecurringTransaction recurring) {
        YearMonth horizon = recurring.isCountsForPreviousMonth() ? horizon().plusMonths(1) : horizon();
        YearMonth month = recurring.getGeneratedUntil() == null
                ? YearMonth.parse(recurring.getStartMonth())
                : YearMonth.parse(recurring.getGeneratedUntil()).plusMonths(1);
        YearMonth last = recurring.getEndMonth() != null && YearMonth.parse(recurring.getEndMonth()).isBefore(horizon)
                ? YearMonth.parse(recurring.getEndMonth())
                : horizon;
        boolean created = false;
        for (; !month.isAfter(last); month = month.plusMonths(1)) {
            transactionService.createRecurringOccurrence(occurrenceRequest(recurring, month, recurring.isPlanned()), recurring.getUser(),
                    recurring, month.toString());
            recurring.setGeneratedUntil(month.toString());
            created = true;
        }
        if (created) {
            recurringRepository.saveAndFlush(recurring);
        }
    }

    private TransactionRequestDTO occurrenceRequest(RecurringTransaction r, YearMonth month, Boolean planned) {
        return new TransactionRequestDTO(
                r.getType(),
                r.getDescription(),
                r.getAmount(),
                r.dateIn(month),
                null,
                r.getCategory().getId(),
                r.getSubcategory() != null ? r.getSubcategory().getId() : null,
                r.getFinancialAccount() != null ? r.getFinancialAccount().getId() : null,
                r.getPaymentMethod(),
                TransactionStatus.PENDING,
                r.planningMonthFor(month).toString(),
                null,
                null,
                planned
        );
    }

    /** Gasto planejado todo mês (#187): só no cartão, para despesa. */
    private static boolean planned(RecurringTransactionRequestDTO request, TransactionService.RecurringLinks links) {
        if (!Boolean.TRUE.equals(request.planned())) return false;
        boolean card = links.account() != null && links.account().getType() == AccountType.CREDIT_CARD;
        if (!card || request.type() != TransactionType.EXPENSE) {
            throw new IllegalArgumentException("Gasto planejado só vale para despesa no cartão de crédito.");
        }
        return true;
    }

    /** Vale para entradas (#168) e contas a pagar (#178); no cartão, o mês é o da fatura. */
    private static boolean countsForPreviousMonth(RecurringTransactionRequestDTO request, TransactionService.RecurringLinks links) {
        boolean card = links.account() != null && links.account().getType() == AccountType.CREDIT_CARD;
        return !card && Boolean.TRUE.equals(request.countsForPreviousMonth());
    }

    /** Próxima data a partir de hoje dentro do período da repetição. */
    static LocalDate nextDate(RecurringTransaction r, LocalDate today) {
        YearMonth month = YearMonth.from(today);
        YearMonth start = YearMonth.parse(r.getStartMonth());
        if (month.isBefore(start)) month = start;
        if (r.dateIn(month).isBefore(today)) month = month.plusMonths(1);
        if (r.getEndMonth() != null && month.isAfter(YearMonth.parse(r.getEndMonth()))) return null;
        return r.dateIn(month);
    }

    private RecurringTransaction lockOwned(Long id, Long userId) {
        recurringRepository.findByIdAndUserId(id, userId).orElseThrow(() -> new RecurringTransactionNotFoundException(id));
        return recurringRepository.findForUpdate(id).orElseThrow(() -> new RecurringTransactionNotFoundException(id));
    }

    private static void validateEnd(String start, String end) {
        if (end != null && YearMonth.parse(end).isBefore(YearMonth.parse(start))) {
            throw new IllegalArgumentException("O último mês não pode ser antes do primeiro.");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String normalize(String description) {
        String trimmed = description == null ? "" : description.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("A descrição é obrigatória");
        }
        return trimmed;
    }

    private YearMonth horizon() {
        return YearMonth.from(today()).plusMonths(1);
    }

    private LocalDate today() {
        return invoiceService.billingToday();
    }
}
