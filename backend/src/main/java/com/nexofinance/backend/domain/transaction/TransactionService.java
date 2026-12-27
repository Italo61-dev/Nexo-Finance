package com.nexofinance.backend.domain.transaction;

import com.nexofinance.backend.common.concurrency.ConcurrencyRetryExecutor;
import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccount;
import com.nexofinance.backend.domain.account.FinancialAccountRepository;
import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.budget.BudgetCalculationService;
import com.nexofinance.backend.domain.budget.PlanningContext;
import com.nexofinance.backend.domain.card.InvoiceService;
import com.nexofinance.backend.domain.card.BillingCycle;
import com.nexofinance.backend.domain.card.CreditCard;
import com.nexofinance.backend.domain.card.CreditCardRepository;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.category.Subcategory;
import com.nexofinance.backend.domain.category.SubcategoryRepository;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.category.exception.SubcategoryNotFoundException;
import com.nexofinance.backend.domain.transaction.dto.DayOrderRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionFilterRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.ConfirmPlannedRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.RefundOptionsDTO;
import com.nexofinance.backend.domain.transaction.dto.RefundRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.RefundResultDTO;
import com.nexofinance.backend.domain.transaction.dto.RefundScope;
import com.nexofinance.backend.domain.transaction.dto.TransactionRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionResponseDTO;
import com.nexofinance.backend.domain.transaction.exception.TransactionNotFoundException;
import com.nexofinance.backend.domain.user.User;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern PLANNING_MONTH_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");
    private static final Set<String> ALLOWED_SORT_PROPERTIES = Set.of(
            "id", "type", "description", "amount", "referenceDate", "planningMonth", "paymentDate",
            "status", "createdAt", "updatedAt"
    );

    private final TransactionRepository transactionRepository;
    private final CategoryRepository categoryRepository;
    private final SubcategoryRepository subcategoryRepository;
    private final FinancialAccountRepository financialAccountRepository;
    private final BudgetCalculationService budgetCalculationService;
    private final CreditCardRepository creditCardRepository;
    private final InvoiceService invoiceService;
    private final InstallmentPurchaseRepository installmentPurchaseRepository;
    private final ConcurrencyRetryExecutor concurrencyRetryExecutor;

    @Transactional(readOnly = true)
    public Page<TransactionResponseDTO> listTransactions(
            Long userId,
            TransactionFilterRequestDTO filter,
            Pageable pageable
    ) {
        Pageable safePageable = sanitizePageable(pageable);
        String normalizedMonth = null;
        if (filter != null && filter.month() != null && !filter.month().isBlank()) {
            normalizedMonth = validatePlanningMonth(filter.month());
        }

        final String finalPlanningMonth = normalizedMonth;

        Specification<Transaction> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("user").get("id"), userId));

            if (finalPlanningMonth != null) {
                predicates.add(cb.equal(root.get("planningMonth"), finalPlanningMonth));
            }
            if (filter != null && filter.type() != null) {
                predicates.add(cb.equal(root.get("type"), filter.type()));
            }
            if (filter != null && filter.categoryId() != null) {
                predicates.add(cb.equal(root.get("category").get("id"), filter.categoryId()));
            }
            if (filter != null && filter.financialAccountId() != null) {
                predicates.add(cb.equal(root.get("financialAccount").get("id"), filter.financialAccountId()));
            }
            if (filter != null && filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Transaction> page = transactionRepository.findAll(spec, safePageable);
        java.util.Map<Long, BigDecimal> refunded = transactionRepository.refundTotals(page.getContent());
        return page.map(t -> TransactionResponseDTO.fromEntity(t, refunded.get(t.getId())));
    }

    @Transactional(readOnly = true)
    public TransactionResponseDTO findById(Long id, Long userId) {
        Transaction transaction = transactionRepository.findByIdAndUserIdWithDetails(id, userId)
                .orElseThrow(() -> new TransactionNotFoundException(id));
        return TransactionResponseDTO.fromEntity(transaction, transactionRepository.refundTotals(List.of(transaction)).get(id));
    }

    public TransactionResponseDTO createTransaction(TransactionRequestDTO request, User user) {
        return concurrencyRetryExecutor.executeInTransactionWithRetry(() -> createTransactionInTransaction(request, user));
    }

    public TransactionResponseDTO updateTransaction(Long id, TransactionRequestDTO request, Long userId) {
        return concurrencyRetryExecutor.executeInTransactionWithRetry(() -> updateTransactionInTransaction(id, request, userId));
    }

    public void cancelTransaction(Long id, Long userId) {
        concurrencyRetryExecutor.runInTransactionWithRetry(() -> cancelTransactionInTransaction(id, userId));
    }

    /**
     * Guarda a ordem escolhida para os lançamentos de um dia (#160).
     * Todos precisam ser da pessoa e do mesmo dia: não dá para mover um lançamento para outro dia arrastando.
     */
    @Transactional
    public void reorderDay(DayOrderRequestDTO request, Long userId) {
        List<Long> ids = request.transactionIds();
        if (new java.util.HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("A lista tem lançamentos repetidos.");
        }
        java.util.Map<Long, Transaction> byId = new java.util.HashMap<>();
        for (Transaction transaction : transactionRepository.findAllByUserIdAndIdIn(userId, ids)) {
            byId.put(transaction.getId(), transaction);
        }
        for (Long id : ids) {
            Transaction transaction = byId.get(id);
            if (transaction == null) {
                throw new TransactionNotFoundException(id);
            }
            if (!request.referenceDate().equals(transaction.getReferenceDate())) {
                throw new IllegalArgumentException("Só dá para reordenar lançamentos do mesmo dia.");
            }
        }
        for (int position = 0; position < ids.size(); position++) {
            byId.get(ids.get(position)).setDayPosition(position);
        }
    }

    // ===== Repetições (#125) =====

    /** Categoria, subcategoria e conta já conferidas para uma repetição. */
    public record RecurringLinks(Category category, Subcategory subcategory, FinancialAccount account, PaymentMethod paymentMethod) {
    }

    /**
     * Confere categoria, subcategoria e conta de uma repetição com as mesmas regras de um lançamento.
     * Os ids atuais deixam manter um vínculo que foi arquivado depois.
     */
    public RecurringLinks resolveRecurringLinks(TransactionType type, Long categoryId, Long subcategoryId,
                                                Long accountId, PaymentMethod paymentMethod, Long userId,
                                                RecurringTransaction current) {
        validateRequiredFields(type, LocalDate.now());
        Category category = resolveAllowedCategory(categoryId, userId, type,
                current != null ? current.getCategory().getId() : null);
        Subcategory subcategory = resolveAllowedSubcategory(subcategoryId, category, userId,
                current != null && current.getSubcategory() != null ? current.getSubcategory().getId() : null);
        FinancialAccount account = resolveAllowedAccount(accountId, userId,
                current != null && current.getFinancialAccount() != null ? current.getFinancialAccount().getId() : null);
        if (type == TransactionType.INCOME && account != null && account.getType() == AccountType.CREDIT_CARD) {
            throw new IllegalArgumentException("Receita não pode ser lançada no cartão de crédito.");
        }
        return new RecurringLinks(category, subcategory, account, resolvePaymentMethod(account, paymentMethod));
    }

    /** Cria a ocorrência de um mês, com as mesmas regras de um lançamento (teto, fatura, alertas). */
    public TransactionResponseDTO createRecurringOccurrence(TransactionRequestDTO request, User user,
                                                            RecurringTransaction recurring, String month) {
        return concurrencyRetryExecutor.executeInTransactionWithRetry(
                () -> createTransactionInTransaction(request, user, recurring, month));
    }

    /** Aplica a mudança da repetição numa ocorrência, sem marcá-la como editada à mão. */
    public TransactionResponseDTO updateRecurringOccurrence(Long id, TransactionRequestDTO request, Long userId) {
        return concurrencyRetryExecutor.executeInTransactionWithRetry(
                () -> updateTransactionInTransaction(id, request, userId, true));
    }

    /**
     * Estorno de compra no cartão (#106): um lançamento separado, ligado à compra, que a compensa.
     * Entra na fatura da data do estorno (antes do fechamento, a atual; depois, a seguinte) e
     * libera o teto do mês de planejamento dessa fatura. A compra original continua registrada.
     * Na compra parcelada (#183), cada parcela estornada ganha o seu estorno; a parcela de uma fatura
     * futura é estornada na própria fatura, que fica zerada.
     */
    public RefundResultDTO refundTransaction(Long id, RefundRequestDTO request, User user) {
        return concurrencyRetryExecutor.executeInTransactionWithRetry(() -> refundInTransaction(id, request, user));
    }

    /** Quanto ainda dá para estornar só desta parcela, dela em diante e da compra inteira (#183). */
    @Transactional(readOnly = true)
    public RefundOptionsDTO refundOptions(Long id, Long userId) {
        Transaction purchase = transactionRepository.findByIdAndUserIdWithDetails(id, userId)
                .orElseThrow(() -> new TransactionNotFoundException(id));
        validateRefundable(purchase);
        List<Transaction> parcels = purchase.isInstallment()
                ? transactionRepository.findInstallments(purchase.getInstallmentPurchase().getId())
                : List.of(purchase);
        List<Refundable> remaining = refundableParcels(purchase, parcels, RefundScope.REMAINING);
        List<Refundable> whole = refundableParcels(purchase, parcels, RefundScope.PURCHASE);
        BigDecimal installment = refundableParcels(purchase, parcels, RefundScope.INSTALLMENT).stream()
                .map(Refundable::left).findFirst().orElse(BigDecimal.ZERO);
        return new RefundOptionsDTO(installment, total(remaining), remaining.size(), total(whole), whole.size());
    }

    /** Parcela com o que ainda falta estornar dela. */
    private record Refundable(Transaction parcel, BigDecimal left) {
    }

    /**
     * O que cada alcance estorna (#183), numa só regra para as opções e para o estorno: parcelas não excluídas,
     * a partir da escolhida (ou da 1ª, na compra inteira), que ainda têm algo a estornar.
     */
    private List<Refundable> refundableParcels(Transaction opened, List<Transaction> parcels, RefundScope scope) {
        int from = scope == RefundScope.PURCHASE ? 1 : installmentNumber(opened);
        List<Transaction> chosen = parcels.stream()
                .filter(t -> t.getStatus() != TransactionStatus.CANCELED)
                .filter(t -> scope == RefundScope.INSTALLMENT ? t.getId().equals(opened.getId()) : installmentNumber(t) >= from)
                .toList();
        java.util.Map<Long, BigDecimal> refunded = transactionRepository.refundTotals(chosen);
        List<Refundable> result = new ArrayList<>();
        for (Transaction parcel : chosen) {
            BigDecimal left = parcel.getAmount().subtract(Objects.requireNonNullElse(refunded.get(parcel.getId()), BigDecimal.ZERO));
            if (left.signum() > 0) result.add(new Refundable(parcel, left));
        }
        return result;
    }

    private static BigDecimal total(List<Refundable> parcels) {
        return parcels.stream().map(Refundable::left).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private RefundResultDTO refundInTransaction(Long id, RefundRequestDTO request, User user) {
        // Na parcelada, trava antes a compra toda (mesma ordem de editar e excluir): estornos, edições e
        // exclusões da mesma compra passam um de cada vez. Depois trava o cartão, antes de ler as parcelas:
        // a troca de vencimento muda as datas delas e não se cruza com o estorno (#192).
        Optional<Long> group = transactionRepository.findInstallmentPurchaseId(id, user.getId());
        if (group.isPresent()) {
            installmentPurchaseRepository.lockById(group.get());
            creditCardRepository.findIdByTransaction(id, user.getId()).ifPresent(creditCardRepository::lockById);
        }
        Transaction purchase = transactionRepository.findForUpdate(id, user.getId())
                .orElseThrow(() -> new TransactionNotFoundException(id));
        List<Transaction> parcels = purchase.isInstallment()
                ? transactionRepository.findInstallments(purchase.getInstallmentPurchase().getId())
                : List.of(purchase);
        validateRefundable(purchase);

        RefundScope scope = purchase.isInstallment() && request.scope() != null ? request.scope() : RefundScope.INSTALLMENT;
        LocalDate refundDate = request.refundDate();
        LocalDate purchaseDate = purchase.isInstallment() ? purchase.getInstallmentPurchase().getPurchaseDate() : purchase.getReferenceDate();
        if (refundDate.isBefore(purchaseDate)) {
            throw new IllegalArgumentException("O estorno não pode ser antes da data da compra.");
        }
        LocalDate today = invoiceService.billingToday();
        if (today != null && refundDate.isAfter(today)) {
            throw new IllegalArgumentException("A data do estorno não pode ser no futuro.");
        }

        if (scope == RefundScope.INSTALLMENT) {
            if (request.amount() == null) {
                throw new IllegalArgumentException("Informe o valor do estorno");
            }
            BigDecimal amount = validateAndNormalizeAmount(request.amount());
            BigDecimal available = refundableParcels(purchase, parcels, RefundScope.INSTALLMENT).stream()
                    .map(Refundable::left).findFirst().orElse(BigDecimal.ZERO);
            if (available.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException(purchase.isInstallment()
                        ? "Esta parcela já foi estornada por inteiro."
                        : "Esta compra já foi estornada por inteiro.");
            }
            if (amount.compareTo(available) > 0) {
                throw new IllegalArgumentException(String.format(
                        "O estorno passa do valor da %s. Ainda dá para estornar R$ %s.",
                        purchase.isInstallment() ? "parcela" : "compra",
                        available.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',')));
            }
            Transaction saved = saveRefund(purchase, amount, refundDate, refundMonth(purchase, refundDate, user), user);
            budgetCalculationService.recalculateContexts(user.getId(), List.of(
                    new PlanningContext(purchase.getCategory().getId(), saved.getPlanningMonth())));
            return new RefundResultDTO(TransactionResponseDTO.fromEntity(saved), List.of(saved.getPlanningMonth()));
        }

        // Várias parcelas: cada uma é estornada pelo que ainda falta, e o total nunca passa da compra.
        List<PlanningContext> contexts = new ArrayList<>();
        Transaction answer = null;
        // O mês da fatura do dia do estorno é o mesmo para todas as parcelas já lançadas: calcula uma vez só.
        String refundMonth = refundMonth(purchase, refundDate, user);
        for (Refundable item : refundableParcels(purchase, parcels, scope)) {
            Transaction saved = saveRefund(item.parcel(), item.left(), refundDate, refundMonth, user);
            contexts.add(new PlanningContext(item.parcel().getCategory().getId(), saved.getPlanningMonth()));
            if (answer == null || item.parcel().getId().equals(id)) answer = saved;
        }
        if (answer == null) {
            throw new IllegalArgumentException(scope == RefundScope.PURCHASE
                    ? "Esta compra já foi estornada por inteiro."
                    : "Esta parcela e as próximas já foram estornadas por inteiro.");
        }
        budgetCalculationService.recalculateContexts(user.getId(), contexts);
        log.info("Estorno de {} parcelas da compra parcelada ID {} registrado pelo usuário {}",
                contexts.size(), purchase.getInstallmentPurchase().getId(), user.getId());
        List<String> months = contexts.stream().map(PlanningContext::planningMonth).distinct().toList();
        return new RefundResultDTO(TransactionResponseDTO.fromEntity(answer), months);
    }

    /** Mês de planejamento da fatura em que entra um estorno feito em {@code refundDate}. */
    private String refundMonth(Transaction purchase, LocalDate refundDate, User user) {
        return cardInvoicePlanningMonth(purchase.getFinancialAccount(), user.getId(), refundDate)
                .orElseGet(() -> YearMonth.from(refundDate).toString());
    }

    private void validateRefundable(Transaction purchase) {
        FinancialAccount account = purchase.getFinancialAccount();
        if (purchase.isRefund()) {
            throw new IllegalArgumentException("Não dá para estornar um estorno.");
        }
        if (purchase.getType() != TransactionType.EXPENSE || account == null || account.getType() != AccountType.CREDIT_CARD) {
            throw new IllegalArgumentException("Só compras no cartão de crédito podem ser estornadas.");
        }
        if (purchase.getStatus() == TransactionStatus.CANCELED) {
            throw new IllegalArgumentException("Esta compra foi excluída e não pode ser estornada.");
        }
    }

    private static int installmentNumber(Transaction parcel) {
        return parcel.getInstallmentNumber() != null ? parcel.getInstallmentNumber() : 1;
    }

    /**
     * Grava o estorno de uma compra ou parcela. A parcela de uma fatura futura é estornada na própria
     * fatura (#183); as demais entram na fatura da data do estorno.
     */
    private Transaction saveRefund(Transaction purchase, BigDecimal amount, LocalDate refundDate, String refundMonth, User user) {
        FinancialAccount account = purchase.getFinancialAccount();
        boolean futureParcel = purchase.isInstallment() && purchase.getReferenceDate().isAfter(refundDate);
        LocalDate date = futureParcel ? purchase.getReferenceDate() : refundDate;
        String planningMonth = futureParcel ? purchase.getPlanningMonth() : refundMonth;
        String description = "Estorno: " + purchase.getDescription();
        if (purchase.isInstallment()) {
            description += " (" + installmentNumber(purchase) + "/" + purchase.getInstallmentPurchase().getInstallmentCount() + ")";
        }
        Transaction refund = Transaction.builder()
                .user(user)
                .type(TransactionType.EXPENSE)
                .description(description.length() > 255 ? description.substring(0, 255) : description)
                .amount(amount)
                .referenceDate(date)
                .planningMonth(planningMonth)
                .paymentDate(date)
                .category(purchase.getCategory())
                .subcategory(purchase.getSubcategory())
                .financialAccount(account)
                .paymentMethod(PaymentMethod.CREDIT_CARD)
                .status(TransactionStatus.PAID)
                .refund(true)
                .refundOf(purchase)
                .build();
        Transaction saved = transactionRepository.saveAndFlush(refund);
        log.info("Estorno ID {} da compra ID {} registrado pelo usuário {} no planejamento {}",
                saved.getId(), purchase.getId(), user.getId(), planningMonth);
        return saved;
    }

    private TransactionResponseDTO createTransactionInTransaction(TransactionRequestDTO request, User user) {
        return createTransactionInTransaction(request, user, null, null);
    }

    private TransactionResponseDTO createTransactionInTransaction(
            TransactionRequestDTO request, User user, RecurringTransaction recurring, String recurrenceMonth) {
        String description = normalizeDescription(request.description());
        BigDecimal amount = validateAndNormalizeAmount(request.amount());
        validateRequiredFields(request.type(), request.referenceDate());
        Category category = resolveAllowedCategory(request.categoryId(), user.getId(), request.type(), null);
        Subcategory subcategory = resolveAllowedSubcategory(request.subcategoryId(), category, user.getId(), null);
        FinancialAccount account = resolveAllowedAccount(request.financialAccountId(), user.getId(), null);
        boolean refund = Boolean.TRUE.equals(request.refund());
        if (refund) {
            validateStandaloneRefund(request, account);
        }
        boolean planned = Boolean.TRUE.equals(request.planned());
        if (planned) {
            validatePlanned(request.type(), account, refund, request.installments());
        }
        if (wantsInstallments(request.installments())) {
            return createInstallments(request, user, description, amount, category, subcategory, account);
        }
        String planningMonth = cardInvoicePlanningMonth(account, user.getId(), request.referenceDate())
                .orElseGet(() -> resolvePlanningMonth(request.planningMonth(), request.referenceDate()));
        TransactionStatus status = refund ? TransactionStatus.PAID
                : planned ? TransactionStatus.PENDING
                : request.status() != null ? request.status() : TransactionStatus.PENDING;

        Transaction transaction = Transaction.builder()
                .user(user)
                .type(request.type())
                .description(description)
                .amount(amount)
                .referenceDate(request.referenceDate())
                .planningMonth(planningMonth)
                .paymentDate(request.paymentDate())
                .category(category)
                .subcategory(subcategory)
                .financialAccount(account)
                .paymentMethod(resolvePaymentMethod(account, request.paymentMethod()))
                .status(status)
                .refund(refund)
                .planned(planned)
                .recurringTransaction(recurring)
                .recurrenceMonth(recurrenceMonth)
                .build();

        Transaction saved = transactionRepository.saveAndFlush(transaction);

        if (saved.getType() == TransactionType.EXPENSE && saved.getStatus() != TransactionStatus.CANCELED) {
            budgetCalculationService.recalculateContexts(user.getId(), List.of(
                    new PlanningContext(saved.getCategory().getId(), saved.getPlanningMonth())
            ));
        }

        log.info("Lançamento financeiro ID {} ({}) criado para usuário {} no planejamento {}",
                saved.getId(), saved.getType(), user.getId(), saved.getPlanningMonth());
        return TransactionResponseDTO.fromEntity(saved);
    }

    private TransactionResponseDTO updateTransactionInTransaction(Long id, TransactionRequestDTO request, Long userId) {
        return updateTransactionInTransaction(id, request, userId, false);
    }

    private TransactionResponseDTO updateTransactionInTransaction(
            Long id, TransactionRequestDTO request, Long userId, boolean fromRecurrence) {
        // Mesma trava do estorno (#183): editar a parcelada não se cruza com um estorno dela.
        transactionRepository.findInstallmentPurchaseId(id, userId).ifPresent(installmentPurchaseRepository::lockById);
        String description = normalizeDescription(request.description());
        BigDecimal amount = validateAndNormalizeAmount(request.amount());
        validateRequiredFields(request.type(), request.referenceDate());

        Transaction existing = transactionRepository.findByIdAndUserIdWithDetails(id, userId)
                .orElseThrow(() -> new TransactionNotFoundException(id));
        if (existing.getRefundOf() != null) {
            throw new IllegalArgumentException("Um estorno de compra não pode ser editado. Exclua e registre de novo.");
        }
        if (Boolean.TRUE.equals(request.refund()) && !existing.isRefund()) {
            throw new IllegalArgumentException("Não dá para transformar um lançamento em estorno. Lance um estorno novo.");
        }
        if (existing.isRefund()) {
            FinancialAccount refundAccount = resolveAllowedAccount(request.financialAccountId(), userId,
                    existing.getFinancialAccount() != null ? existing.getFinancialAccount().getId() : null);
            validateStandaloneRefund(request, refundAccount);
        }
        boolean planned = request.planned() != null ? request.planned() : existing.isPlanned();
        if (planned && (existing.isInstallment() || wantsInstallments(request.installments()))) {
            throw new IllegalArgumentException("Gasto planejado não pode ser parcelado. Lance à vista ou desmarque \"Planejado\".");
        }
        if (existing.isInstallment() || wantsInstallments(request.installments())) {
            return updateInstallments(existing, request, userId, description, amount);
        }
        BigDecimal refunded = Objects.requireNonNullElse(transactionRepository.sumActiveRefunds(existing.getId()), BigDecimal.ZERO);
        if (refunded.compareTo(BigDecimal.ZERO) > 0) {
            boolean sameLinks = request.type() == existing.getType()
                    && Objects.equals(request.categoryId(), existing.getCategory().getId())
                    && Objects.equals(request.subcategoryId(), existing.getSubcategory() != null ? existing.getSubcategory().getId() : null)
                    && Objects.equals(request.financialAccountId(), existing.getFinancialAccount() != null ? existing.getFinancialAccount().getId() : null);
            if (!sameLinks) {
                throw new IllegalArgumentException("Esta compra tem estorno: não dá para mudar o tipo, a categoria ou a conta.");
            }
            if (amount.compareTo(refunded) < 0) {
                throw new IllegalArgumentException("O valor da compra não pode ficar menor que o já estornado.");
            }
        }

        TransactionType oldType = existing.getType();
        Long oldCategoryId = existing.getCategory().getId();
        Long oldSubcategoryId = existing.getSubcategory() != null ? existing.getSubcategory().getId() : null;
        Long oldAccountId = existing.getFinancialAccount() != null ? existing.getFinancialAccount().getId() : null;
        String oldPlanningMonth = existing.getPlanningMonth();

        Category category = resolveAllowedCategory(request.categoryId(), userId, request.type(), oldCategoryId);
        Subcategory subcategory = resolveAllowedSubcategory(request.subcategoryId(), category, userId, oldSubcategoryId);
        FinancialAccount account = resolveAllowedAccount(request.financialAccountId(), userId, oldAccountId);
        boolean accountChanged = !Objects.equals(oldAccountId, account != null ? account.getId() : null);
        String newPlanningMonth = cardInvoicePlanningMonth(account, userId, request.referenceDate())
                .orElseGet(() -> resolvePlanningMonthForUpdate(
                        request.planningMonth(),
                        request.referenceDate(),
                        accountChanged ? null : existing.getReferenceDate(),
                        accountChanged ? null : existing.getPlanningMonth()
                ));
        if (planned) {
            validatePlanned(request.type(), account, existing.isRefund(), request.installments());
        }
        TransactionStatus newStatus = existing.isRefund() ? TransactionStatus.PAID
                : planned ? TransactionStatus.PENDING
                : request.status() != null ? request.status() : existing.getStatus();

        existing.setType(request.type());
        existing.setDescription(description);
        existing.setAmount(amount);
        existing.setReferenceDate(request.referenceDate());
        existing.setPlanningMonth(newPlanningMonth);
        existing.setPaymentDate(request.paymentDate());
        existing.setCategory(category);
        existing.setSubcategory(subcategory);
        existing.setFinancialAccount(account);
        existing.setPaymentMethod(resolvePaymentMethod(account, request.paymentMethod()));
        existing.setStatus(newStatus);
        // Editado, o planejado volta a valer no teto; se o mês já passou, a liberação do fim do mês roda de novo.
        existing.setPlanned(planned);
        existing.setPlanReleased(false);
        if (existing.getRecurringTransaction() != null && !fromRecurrence) {
            existing.setManuallyEdited(true);
        }

        Transaction updated = transactionRepository.saveAndFlush(existing);

        List<PlanningContext> contextsToRecalculate = new ArrayList<>();
        if (oldType == TransactionType.EXPENSE) {
            contextsToRecalculate.add(new PlanningContext(oldCategoryId, oldPlanningMonth));
        }
        if (updated.getType() == TransactionType.EXPENSE) {
            contextsToRecalculate.add(new PlanningContext(
                    updated.getCategory().getId(),
                    updated.getPlanningMonth()
            ));
        }
        budgetCalculationService.recalculateContexts(userId, contextsToRecalculate);

        log.info("Lançamento financeiro ID {} atualizado pelo usuário {}", id, userId);
        return TransactionResponseDTO.fromEntity(updated, refunded);
    }

    private void cancelTransactionInTransaction(Long id, Long userId) {
        // Mesma trava do estorno (#183): excluir não se cruza com um estorno da mesma compra.
        transactionRepository.findInstallmentPurchaseId(id, userId).ifPresent(installmentPurchaseRepository::lockById);
        Transaction existing = transactionRepository.findByIdAndUserIdWithDetails(id, userId)
                .orElseThrow(() -> new TransactionNotFoundException(id));

        if (existing.getStatus() == TransactionStatus.CANCELED) {
            return;
        }

        // Excluir uma parcela exclui a compra parcelada inteira (#112).
        List<Transaction> toCancel = existing.isInstallment()
                ? transactionRepository.findInstallments(existing.getInstallmentPurchase().getId()).stream()
                        .filter(t -> t.getStatus() != TransactionStatus.CANCELED).toList()
                : List.of(existing);

        List<PlanningContext> contexts = new ArrayList<>();
        for (Transaction tx : toCancel) {
            tx.setStatus(TransactionStatus.CANCELED);
            transactionRepository.saveAndFlush(tx);
            if (tx.getType() == TransactionType.EXPENSE) {
                contexts.add(new PlanningContext(tx.getCategory().getId(), tx.getPlanningMonth()));
            }
            // Excluir a compra exclui também os estornos dela.
            if (!tx.isRefund()) {
                for (Transaction refund : transactionRepository.findActiveRefunds(tx.getId())) {
                    refund.setStatus(TransactionStatus.CANCELED);
                    transactionRepository.save(refund);
                    contexts.add(new PlanningContext(refund.getCategory().getId(), refund.getPlanningMonth()));
                }
            }
        }
        transactionRepository.flush();
        budgetCalculationService.recalculateContexts(userId, contexts);

        log.info("Lançamento financeiro ID {} cancelado logicamente pelo usuário {}", id, userId);
    }

    // ===== Compra parcelada (#112) =====

    private static final int MAX_INSTALLMENTS = 24;

    /** Estorno avulso (#116): só em cartão, como despesa (libera o teto), sem parcelas e sem data futura. */
    private void validateStandaloneRefund(TransactionRequestDTO request, FinancialAccount account) {
        if (request.type() != TransactionType.EXPENSE || account == null || account.getType() != AccountType.CREDIT_CARD) {
            throw new IllegalArgumentException("Estorno só pode ser lançado num cartão de crédito.");
        }
        if (wantsInstallments(request.installments())) {
            throw new IllegalArgumentException("Estorno não pode ser parcelado.");
        }
        LocalDate today = invoiceService.billingToday();
        if (today != null && request.referenceDate() != null && request.referenceDate().isAfter(today)) {
            throw new IllegalArgumentException("A data do estorno não pode ser no futuro.");
        }
    }

    /** Gasto planejado (#187): só despesa à vista no cartão de crédito. */
    private void validatePlanned(TransactionType type, FinancialAccount account, boolean refund, Integer installments) {
        if (type != TransactionType.EXPENSE || account == null || account.getType() != AccountType.CREDIT_CARD) {
            throw new IllegalArgumentException("Gasto planejado só vale para despesa no cartão de crédito.");
        }
        if (refund) {
            throw new IllegalArgumentException("Estorno não pode ser planejado.");
        }
        if (wantsInstallments(installments)) {
            throw new IllegalArgumentException("Gasto planejado não pode ser parcelado. Lance à vista ou desmarque \"Planejado\".");
        }
    }

    // ===== Gasto planejado (#187) =====

    /**
     * "Já comprei": o planejado vira compra de verdade, com a data e o valor reais, na fatura dessa data.
     * O mesmo lançamento muda, então o teto troca o planejado pelo real sem contar duas vezes.
     */
    public TransactionResponseDTO confirmPlanned(Long id, ConfirmPlannedRequestDTO request, Long userId) {
        return concurrencyRetryExecutor.executeInTransactionWithRetry(() -> confirmPlannedInTransaction(id, request, userId));
    }

    private TransactionResponseDTO confirmPlannedInTransaction(Long id, ConfirmPlannedRequestDTO request, Long userId) {
        Transaction existing = transactionRepository.findForUpdate(id, userId)
                .orElseThrow(() -> new TransactionNotFoundException(id));
        if (!existing.isPlanned() || existing.getStatus() == TransactionStatus.CANCELED) {
            throw new IllegalArgumentException("Este lançamento não é um gasto planejado.");
        }
        if (request.referenceDate() == null) {
            throw new IllegalArgumentException("Informe a data da compra");
        }
        LocalDate today = invoiceService.billingToday();
        if (today != null && request.referenceDate().isAfter(today)) {
            throw new IllegalArgumentException("A data da compra não pode ser no futuro.");
        }
        BigDecimal amount = validateAndNormalizeAmount(request.amount());
        String oldMonth = existing.getPlanningMonth();
        String newMonth = cardInvoicePlanningMonth(existing.getFinancialAccount(), userId, request.referenceDate())
                .orElseGet(() -> YearMonth.from(request.referenceDate()).toString());

        existing.setPlanned(false);
        existing.setPlanReleased(false);
        existing.setAmount(amount);
        existing.setReferenceDate(request.referenceDate());
        existing.setPlanningMonth(newMonth);
        if (existing.getRecurringTransaction() != null) {
            existing.setManuallyEdited(true);
        }
        Transaction saved = transactionRepository.saveAndFlush(existing);
        Long categoryId = saved.getCategory().getId();
        budgetCalculationService.recalculateContexts(userId, List.of(
                new PlanningContext(categoryId, oldMonth), new PlanningContext(categoryId, newMonth)));
        log.info("Gasto planejado ID {} confirmado pelo usuário {} na fatura de planejamento {}", id, userId, newMonth);
        return TransactionResponseDTO.fromEntity(saved);
    }

    /**
     * Fim do mês sem confirmação (#187): o planejado de um mês que já acabou sai do teto e fica "Não feito".
     * Ainda dá para confirmar depois com "Já comprei".
     */
    public void releaseExpiredPlans(Long userId) {
        LocalDate today = invoiceService.billingToday();
        String currentMonth = YearMonth.from(today).toString();
        concurrencyRetryExecutor.executeInTransactionWithRetry(() -> {
            List<Transaction> expired = transactionRepository.findPlansToRelease(userId, currentMonth);
            if (expired.isEmpty()) return null;
            List<PlanningContext> contexts = new ArrayList<>();
            for (Transaction tx : expired) {
                tx.setPlanReleased(true);
                contexts.add(new PlanningContext(tx.getCategory().getId(), tx.getPlanningMonth()));
            }
            transactionRepository.saveAllAndFlush(expired);
            budgetCalculationService.recalculateContexts(userId, contexts);
            log.info("{} gasto(s) planejado(s) do usuário {} liberado(s) do teto no fim do mês", expired.size(), userId);
            return null;
        });
    }

    /**
     * Planejados para perguntar "Você fez esse gasto?" (#187): os do mês atual nos últimos 3 dias do mês
     * e os "Não feito" do mês anterior.
     */
    @Transactional(readOnly = true)
    public List<TransactionResponseDTO> plannedToAsk(Long userId) {
        LocalDate today = invoiceService.billingToday();
        YearMonth current = YearMonth.from(today);
        boolean monthEnding = !today.isBefore(current.atEndOfMonth().minusDays(2));
        return transactionRepository.findPlannedToAsk(userId, current.minusMonths(1).toString(), current.toString()).stream()
                .filter(tx -> tx.isPlanReleased() || (monthEnding && tx.getPlanningMonth().equals(current.toString())))
                .map(TransactionResponseDTO::fromEntity)
                .toList();
    }

    private boolean wantsInstallments(Integer installments) {
        return installments != null && installments > 1;
    }

    private TransactionResponseDTO createInstallments(TransactionRequestDTO request, User user, String description, BigDecimal total,
                                                      Category category, Subcategory subcategory, FinancialAccount account) {
        CreditCard card = requireInstallmentCard(request, account, user.getId());
        InstallmentPurchase purchase = installmentPurchaseRepository.save(InstallmentPurchase.builder()
                .user(user)
                .totalAmount(total)
                .installmentCount(request.installments())
                .purchaseDate(request.referenceDate())
                .build());
        TransactionStatus status = request.status() != null ? request.status() : TransactionStatus.PENDING;
        List<PlanningContext> contexts = new ArrayList<>();
        List<Transaction> parcels = schedule(card, purchase, new ArrayList<>(), user, description, category, subcategory, account,
                status, request.paymentDate(), contexts);
        budgetCalculationService.recalculateContexts(user.getId(), contexts);
        log.info("Compra parcelada ID {} em {}x criada para usuário {}", purchase.getId(), purchase.getInstallmentCount(), user.getId());
        return TransactionResponseDTO.fromEntity(parcels.get(0));
    }

    private TransactionResponseDTO updateInstallments(Transaction existing, TransactionRequestDTO request, Long userId,
                                                      String description, BigDecimal total) {
        InstallmentPurchase purchase = existing.getInstallmentPurchase();
        if (purchase != null && transactionRepository.hasActiveRefundsInInstallments(purchase.getId())) {
            throw new IllegalArgumentException("Esta compra tem estorno: exclua o estorno antes de editar a compra.");
        }
        if (purchase == null && Objects.requireNonNullElse(transactionRepository.sumActiveRefunds(existing.getId()), BigDecimal.ZERO)
                .compareTo(BigDecimal.ZERO) > 0) {
            throw new IllegalArgumentException("Esta compra tem estorno: exclua o estorno antes de parcelar.");
        }
        Long oldCategoryId = existing.getCategory().getId();
        Long oldSubcategoryId = existing.getSubcategory() != null ? existing.getSubcategory().getId() : null;
        Long oldAccountId = existing.getFinancialAccount() != null ? existing.getFinancialAccount().getId() : null;
        Category category = resolveAllowedCategory(request.categoryId(), userId, request.type(), oldCategoryId);
        Subcategory subcategory = resolveAllowedSubcategory(request.subcategoryId(), category, userId, oldSubcategoryId);
        FinancialAccount account = resolveAllowedAccount(request.financialAccountId(), userId, oldAccountId);
        int count = request.installments() != null ? request.installments()
                : purchase != null ? purchase.getInstallmentCount() : 1;
        TransactionRequestDTO effective = new TransactionRequestDTO(request.type(), description, total, request.referenceDate(),
                request.paymentDate(), request.categoryId(), request.subcategoryId(), request.financialAccountId(),
                request.paymentMethod(), request.status(), null, count);
        CreditCard card = requireInstallmentCard(effective, account, userId);

        List<Transaction> current = new ArrayList<>(purchase != null ? transactionRepository.findInstallments(purchase.getId()) : List.of(existing));
        if (purchase == null) {
            purchase = InstallmentPurchase.builder().user(existing.getUser()).build();
        }
        purchase.setTotalAmount(total);
        purchase.setInstallmentCount(count);
        purchase.setPurchaseDate(request.referenceDate());
        purchase = installmentPurchaseRepository.save(purchase);

        List<PlanningContext> contexts = new ArrayList<>();
        for (Transaction tx : current) {
            if (tx.getStatus() != TransactionStatus.CANCELED) {
                contexts.add(new PlanningContext(tx.getCategory().getId(), tx.getPlanningMonth()));
            }
        }
        TransactionStatus status = request.status() != null ? request.status() : existing.getStatus();
        List<Transaction> parcels = schedule(card, purchase, current, existing.getUser(), description, category, subcategory, account,
                status, request.paymentDate(), contexts);
        budgetCalculationService.recalculateContexts(userId, contexts);

        int number = existing.getInstallmentNumber() != null ? existing.getInstallmentNumber() : 1;
        Transaction edited = parcels.get(Math.min(number, parcels.size()) - 1);
        log.info("Compra parcelada ID {} atualizada ({}x) pelo usuário {}", purchase.getId(), count, userId);
        return TransactionResponseDTO.fromEntity(edited);
    }

    private CreditCard requireInstallmentCard(TransactionRequestDTO request, FinancialAccount account, Long userId) {
        if (request.type() != TransactionType.EXPENSE || account == null || account.getType() != AccountType.CREDIT_CARD) {
            throw new IllegalArgumentException("Parcelamento só vale para compras no cartão de crédito.");
        }
        if (request.installments() == null || request.installments() < 1 || request.installments() > MAX_INSTALLMENTS) {
            throw new IllegalArgumentException("O número de parcelas deve ser de 1 a 24.");
        }
        return creditCardRepository.findByAccountIdAndUserId(account.getId(), userId)
                .orElseThrow(() -> new IllegalArgumentException("Parcelamento só vale para compras no cartão de crédito."));
    }

    /**
     * Distribui a compra em parcelas, uma por fatura seguida. Reaproveita as parcelas que já existem
     * (pelo número) e cancela as que sobram. A sobra dos centavos fica na 1ª parcela.
     */
    private List<Transaction> schedule(CreditCard card, InstallmentPurchase purchase, List<Transaction> current, User user,
                                       String description, Category category, Subcategory subcategory, FinancialAccount account,
                                       TransactionStatus status, LocalDate paymentDate, List<PlanningContext> contexts) {
        int count = purchase.getInstallmentCount();
        List<BigDecimal> amounts = splitInstallments(purchase.getTotalAmount(), count);
        List<BillingCycle> cycles = invoiceService.installmentCycles(card, purchase.getPurchaseDate(), count);
        java.util.Map<Integer, Transaction> byNumber = new java.util.HashMap<>();
        List<Transaction> leftovers = new ArrayList<>();
        for (Transaction tx : current) {
            int number = tx.getInstallmentNumber() != null ? tx.getInstallmentNumber() : 1;
            if (number <= count && !byNumber.containsKey(number)) byNumber.put(number, tx);
            else leftovers.add(tx);
        }

        List<Transaction> parcels = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            BillingCycle cycle = cycles.get(i - 1);
            Transaction parcel = byNumber.getOrDefault(i, Transaction.builder().user(user).build());
            parcel.setType(TransactionType.EXPENSE);
            parcel.setDescription(description);
            parcel.setAmount(amounts.get(i - 1));
            parcel.setReferenceDate(InvoiceService.installmentDate(purchase.getPurchaseDate(), i, cycle));
            parcel.setPlanningMonth(cycle.planningMonth().toString());
            parcel.setPaymentDate(paymentDate);
            parcel.setCategory(category);
            parcel.setSubcategory(subcategory);
            parcel.setFinancialAccount(account);
            parcel.setPaymentMethod(PaymentMethod.CREDIT_CARD);
            parcel.setStatus(status);
            parcel.setInstallmentPurchase(purchase);
            parcel.setInstallmentNumber(i);
            parcels.add(transactionRepository.save(parcel));
            if (status != TransactionStatus.CANCELED) {
                contexts.add(new PlanningContext(category.getId(), parcel.getPlanningMonth()));
            }
        }
        for (Transaction extra : leftovers) {
            extra.setStatus(TransactionStatus.CANCELED);
            transactionRepository.save(extra);
        }
        transactionRepository.flush();
        return parcels;
    }

    /** R$ 100 em 3x = 33,34 + 33,33 + 33,33: os centavos que sobram ficam na 1ª parcela. */
    static List<BigDecimal> splitInstallments(BigDecimal total, int count) {
        BigDecimal base = total.divide(BigDecimal.valueOf(count), 2, RoundingMode.DOWN);
        BigDecimal first = total.subtract(base.multiply(BigDecimal.valueOf(count - 1L)));
        List<BigDecimal> amounts = new ArrayList<>();
        amounts.add(first);
        for (int i = 1; i < count; i++) amounts.add(base);
        return amounts;
    }

    private Category resolveAllowedCategory(
            Long categoryId,
            Long userId,
            TransactionType transactionType,
            Long currentCategoryId
    ) {
        if (categoryId == null) {
            throw new IllegalArgumentException("A categoria é obrigatória");
        }
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        if (!category.isGlobal() && !category.getUser().getId().equals(userId)) {
            log.warn("Acesso negado: usuário {} tentou vincular lançamento à categoria privada ID {} de outro usuário",
                    userId, categoryId);
            throw new CategoryNotFoundException(categoryId);
        }

        boolean keepingSameCategory = Objects.equals(category.getId(), currentCategoryId);
        if (!keepingSameCategory && !Boolean.TRUE.equals(category.getActive())) {
            throw new IllegalArgumentException("Não é permitido vincular lançamento a uma categoria desativada.");
        }

        CategoryType expectedCategoryType = transactionType == TransactionType.INCOME
                ? CategoryType.INCOME
                : CategoryType.EXPENSE;
        if (category.getType() != expectedCategoryType) {
            throw new IllegalArgumentException(
                    "O tipo do lançamento deve coincidir com o tipo da categoria selecionada."
            );
        }

        return category;
    }

    private Subcategory resolveAllowedSubcategory(
            Long subcategoryId,
            Category category,
            Long userId,
            Long currentSubcategoryId
    ) {
        if (subcategoryId == null) {
            return null;
        }
        Subcategory subcategory = subcategoryRepository.findByIdWithCategory(subcategoryId)
                .orElseThrow(() -> new SubcategoryNotFoundException(subcategoryId));

        Category parent = subcategory.getCategory();
        if (!parent.isGlobal() && !parent.getUser().getId().equals(userId)) {
            log.warn("Acesso negado: usuário {} tentou vincular lançamento à subcategoria ID {} de outro usuário",
                    userId, subcategoryId);
            throw new SubcategoryNotFoundException(subcategoryId);
        }

        if (!parent.getId().equals(category.getId())) {
            throw new IllegalArgumentException("A subcategoria informada não pertence à categoria selecionada.");
        }

        boolean keepingSameSubcategory = Objects.equals(subcategory.getId(), currentSubcategoryId);
        if (!keepingSameSubcategory && !Boolean.TRUE.equals(subcategory.getActive())) {
            throw new IllegalArgumentException("Não é permitido vincular lançamento a uma subcategoria desativada.");
        }

        return subcategory;
    }

    private FinancialAccount resolveAllowedAccount(Long accountId, Long userId, Long currentAccountId) {
        if (accountId == null) {
            return null;
        }
        FinancialAccount account = financialAccountRepository.findByIdAndUser_Id(accountId, userId)
                .orElseThrow(() -> new FinancialAccountNotFoundException(accountId));

        boolean keepingSameAccount = Objects.equals(account.getId(), currentAccountId);
        if (!keepingSameAccount && !Boolean.TRUE.equals(account.getActive())) {
            throw new IllegalArgumentException("Não é permitido vincular lançamento a uma conta financeira desativada.");
        }

        return account;
    }

    /**
     * Compra em cartão de crédito conta no mês de planejamento da fatura em que entra (#86),
     * e não no mês da data da compra. Contas sem dados de cartão seguem a regra normal.
     */
    private Optional<String> cardInvoicePlanningMonth(FinancialAccount account, Long userId, LocalDate referenceDate) {
        if (account == null || account.getType() != AccountType.CREDIT_CARD || referenceDate == null) {
            return Optional.empty();
        }
        return creditCardRepository.findByAccountIdAndUserId(account.getId(), userId)
                .map(card -> invoiceService.cycleFor(card, referenceDate).planningMonth().toString());
    }

    private PaymentMethod resolvePaymentMethod(FinancialAccount account, PaymentMethod requested) {
        if (account != null && account.getType() == AccountType.CREDIT_CARD) {
            return PaymentMethod.CREDIT_CARD;
        }
        return requested;
    }

    private Pageable sanitizePageable(Pageable pageable) {
        if (pageable == null) {
            return PageRequest.of(0, 10, Sort.by(Sort.Order.desc("referenceDate"), Sort.Order.desc("id")));
        }

        Sort sort = pageable.getSort();
        if (sort.isSorted()) {
            for (Sort.Order order : sort) {
                if (!ALLOWED_SORT_PROPERTIES.contains(order.getProperty())) {
                    throw new IllegalArgumentException(String.format(
                            "Campo de ordenação não permitido: '%s'. Campos permitidos: %s",
                            order.getProperty(), ALLOWED_SORT_PROPERTIES
                    ));
                }
            }
        } else {
            sort = Sort.by(Sort.Order.desc("referenceDate"), Sort.Order.desc("id"));
        }

        int boundedSize = Math.min(pageable.getPageSize(), MAX_PAGE_SIZE);
        return PageRequest.of(pageable.getPageNumber(), boundedSize, sort);
    }

    private String resolvePlanningMonth(String requestedPlanningMonth, LocalDate referenceDate) {
        if (requestedPlanningMonth != null && !requestedPlanningMonth.isBlank()) {
            return validatePlanningMonth(requestedPlanningMonth);
        }
        return YearMonth.from(referenceDate).toString();
    }

    private String resolvePlanningMonthForUpdate(
            String requestedPlanningMonth,
            LocalDate newReferenceDate,
            LocalDate existingReferenceDate,
            String existingPlanningMonth
    ) {
        if (requestedPlanningMonth != null && !requestedPlanningMonth.isBlank()) {
            return validatePlanningMonth(requestedPlanningMonth);
        }
        if (existingReferenceDate != null
                && existingPlanningMonth != null
                && !existingPlanningMonth.isBlank()
                && YearMonth.from(existingReferenceDate).equals(YearMonth.from(newReferenceDate))) {
            return existingPlanningMonth;
        }
        return YearMonth.from(newReferenceDate).toString();
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("A descrição do lançamento é obrigatória");
        }
        String trimmed = description.trim();
        if (trimmed.length() > 255) {
            throw new IllegalArgumentException("A descrição deve ter no máximo 255 caracteres");
        }
        return trimmed;
    }

    private BigDecimal validateAndNormalizeAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("O valor do lançamento deve ser maior que zero");
        }
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    private void validateRequiredFields(TransactionType type, LocalDate referenceDate) {
        if (type == null) {
            throw new IllegalArgumentException("O tipo do lançamento é obrigatório");
        }
        if (referenceDate == null) {
            throw new IllegalArgumentException("A data de referência é obrigatória");
        }
    }

    private String validatePlanningMonth(String month) {
        if (!PLANNING_MONTH_PATTERN.matcher(month.trim()).matches()) {
            throw new IllegalArgumentException("O mês de planejamento deve estar no formato YYYY-MM");
        }
        return month.trim();
    }
}
