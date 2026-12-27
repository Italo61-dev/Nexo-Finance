package com.nexofinance.backend.domain.card;

import com.nexofinance.backend.domain.budget.BudgetCalculationService;
import com.nexofinance.backend.domain.budget.PlanningContext;
import com.nexofinance.backend.domain.card.dto.BillingCycleDTO;
import com.nexofinance.backend.domain.card.dto.CardSettingsPreviewDTO;
import com.nexofinance.backend.domain.card.dto.InvoiceDetailResponseDTO;
import com.nexofinance.backend.domain.card.dto.InvoicePaymentDTO;
import com.nexofinance.backend.domain.card.dto.InvoicePaymentRequestDTO;
import com.nexofinance.backend.domain.card.dto.InvoiceResponseDTO;
import com.nexofinance.backend.domain.card.exception.CreditCardNotFoundException;
import com.nexofinance.backend.domain.card.exception.InvoiceNotFoundException;
import com.nexofinance.backend.domain.transaction.Transaction;
import com.nexofinance.backend.domain.transaction.TransactionRepository;
import com.nexofinance.backend.domain.transaction.TransactionStatus;
import com.nexofinance.backend.domain.transaction.TransactionType;
import com.nexofinance.backend.domain.transaction.dto.TransactionResponseDTO;
import com.nexofinance.backend.domain.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;

/**
 * Card invoices (Issue #105, from #86).
 *
 * <p>Invoices form a contiguous chain per card: each one starts on the previous closing date. An invoice is saved,
 * with its dates frozen, as soon as its cycle starts (or a purchase lands in it). Upcoming cycles are only a forecast
 * from the current card settings, so changing due day or closing only affects cycles after the open invoice
 * (decision 6) and never redistributes the history.</p>
 *
 * <p>Purchases belong to an invoice by date range ({@code purchasesFrom <= date < closingDate}). Payments are stored
 * apart from transactions, so paying never consumes a budget nor moves a balance (decisions 9 and 10).</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoiceService {

    private static final ZoneId BILLING_ZONE = ZoneId.of("America/Sao_Paulo");
    private static final int MAX_STEPS = 600;
    /** Teto de faturas futuras na lista: 24 parcelas mais folga para mudanças de vencimento. */
    private static final int UPCOMING_LIMIT = 30;
    private static final int HISTORY_LIMIT = 12;

    private final CardInvoiceRepository invoiceRepository;
    private final InvoicePaymentRepository paymentRepository;
    private final CreditCardRepository creditCardRepository;
    private final com.nexofinance.backend.domain.account.FinancialAccountRepository financialAccountRepository;
    private final TransactionRepository transactionRepository;
    private final BillingCycleCalculator calculator;
    private final BudgetCalculationService budgetCalculationService;
    private final Clock clock;

    /** A cycle, saved or forecast. */
    private record Step(Long id, YearMonth dueMonth, LocalDate from, LocalDate closing, LocalDate due) {
        boolean contains(LocalDate date) {
            return !date.isBefore(from) && date.isBefore(closing);
        }

        BillingCycle toCycle() {
            return new BillingCycle(from, closing.minusDays(1), closing, due, YearMonth.from(closing));
        }
    }

    // ===== Used by cards and transactions =====

    /** Invoice a purchase made on {@code date} with this card falls into. Saves the chain up to today. */
    @Transactional
    public BillingCycle cycleFor(CreditCard card, LocalDate date) {
        List<Step> chain = prepare(card, date);
        return locate(card, chain, date).toCycle();
    }

    /** The invoice of a purchase made on {@code date} and the {@code count - 1} after it: one per installment (#112). */
    @Transactional
    public List<BillingCycle> installmentCycles(CreditCard card, LocalDate date, int count) {
        List<Step> chain = prepare(card, date);
        Step step = locate(card, chain, date);
        List<BillingCycle> cycles = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            cycles.add(step.toCycle());
            step = forward(card, step);
        }
        return cycles;
    }

    /** Date of installment {@code number} (1 = purchase date): same day, months later, kept inside its invoice. */
    public static LocalDate installmentDate(LocalDate purchaseDate, int number, BillingCycle cycle) {
        LocalDate date = purchaseDate.plusMonths(number - 1L);
        if (date.isBefore(cycle.purchasesFrom())) return cycle.purchasesFrom();
        if (date.isAfter(cycle.purchasesUntil())) return cycle.purchasesUntil();
        return date;
    }

    /** The open invoice and the next ones, starting today. */
    @Transactional
    public List<BillingCycle> cycles(CreditCard card, int count) {
        LocalDate today = today();
        List<Step> chain = prepare(card, today);
        Step step = locate(card, chain, today);
        List<BillingCycle> cycles = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            cycles.add(step.toCycle());
            step = forward(card, step);
        }
        return cycles;
    }

    /** Invoice to pay next: the oldest closed one still unpaid, otherwise the one open today. */
    @Transactional
    public InvoiceResponseDTO nextInvoice(CreditCard card) {
        LocalDate today = today();
        List<Step> chain = prepare(card, today);
        Step open = locate(card, chain, today);
        List<InvoiceResponseDTO> all = walk(card, chain, open, today);
        List<InvoiceResponseDTO> recent = all.size() > HISTORY_LIMIT ? all.subList(all.size() - HISTORY_LIMIT, all.size()) : all;
        InvoiceResponseDTO current = null;
        for (InvoiceResponseDTO invoice : recent) {
            if (invoice.status() == InvoiceStatus.CLOSED) return invoice;
            if (invoice.current()) current = invoice;
        }
        return current != null ? current : all.get(all.size() - 1);
    }

    /**
     * Como as faturas ficam se a configuração mudar para {@code dueDay} e {@code closingDaysBeforeDue} (#184):
     * a aberta sem movimento é recalculada, a com movimento continua igual.
     */
    @Transactional
    public CardSettingsPreviewDTO previewSettings(CreditCard card, int dueDay, int closingDaysBeforeDue, int count) {
        if (count < 1 || count > 24) {
            throw new IllegalArgumentException("A quantidade de faturas deve estar entre 1 e 24.");
        }
        CreditCard draft = new CreditCard();
        draft.setAccount(card.getAccount());
        draft.setDueDay(dueDay);
        draft.setClosingDaysBeforeDue(closingDaysBeforeDue);
        LocalDate today = today();
        List<Step> chain = prepare(card, today);
        Step open = chain.get(chain.size() - 1);
        Step moved = reopened(draft, chain, today);
        // Só avisa quando a configuração muda de fato: a aberta pode já estar com as datas de uma mudança anterior.
        boolean changed = dueDay != card.getDueDay() || closingDaysBeforeDue != card.getClosingDaysBeforeDue();
        boolean kept = changed && !moved.equals(open) && hasActivity(card, open);
        Step step = changed && !kept ? moved : open;
        List<BillingCycleDTO> cycles = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            cycles.add(BillingCycleDTO.from(step.toCycle()));
            step = forward(draft, step);
        }
        return new CardSettingsPreviewDTO(kept, cycles);
    }

    /** Freezes the open invoice with the current settings. Call it before the settings change. */
    @Transactional
    public void freezeOpenInvoice(CreditCard card) {
        prepare(card, today());
    }

    /**
     * After the card settings change, purchases dated after the open invoice follow the new forecast.
     * Their planning month is updated and the affected budgets recalculated.
     */
    @Transactional
    public void applySettingsChange(CreditCard card) {
        Long userId = card.getAccount().getUser().getId();
        LocalDate today = today();
        List<Step> chain = prepare(card, today);
        Step open = chain.get(chain.size() - 1);
        LocalDate lastClosing = open.closing();
        // Sem movimento, a fatura aberta já segue a configuração nova (#184); com movimento, ela fica como está.
        Step moved = reopened(card, chain, today);
        if (!moved.equals(open) && !hasActivity(card, open)) {
            CardInvoice invoice = invoiceRepository.findById(open.id()).orElseThrow();
            invoice.setDueMonth(moved.dueMonth().toString());
            invoice.setClosingDate(moved.closing());
            invoice.setDueDate(moved.due());
            invoice.setPlanningMonth(YearMonth.from(moved.closing()).toString());
            invoiceRepository.saveAndFlush(invoice);
            chain.set(chain.size() - 1, moved);
            lastClosing = open.from();
        }
        rescheduleInstallments(card, chain, userId, lastClosing);
        List<PlanningContext> contexts = new ArrayList<>();
        for (Transaction tx : transactionRepository.findCardPurchases(userId, card.getAccount().getId(), lastClosing, LocalDate.of(9999, 1, 1))) {
            String month = locate(card, chain, tx.getReferenceDate()).toCycle().planningMonth().toString();
            if (!month.equals(tx.getPlanningMonth())) {
                if (tx.getType() == TransactionType.EXPENSE) {
                    contexts.add(new PlanningContext(tx.getCategory().getId(), tx.getPlanningMonth()));
                    contexts.add(new PlanningContext(tx.getCategory().getId(), month));
                }
                tx.setPlanningMonth(month);
                transactionRepository.save(tx);
            }
        }
        transactionRepository.flush();
        budgetCalculationService.recalculateContexts(userId, contexts);
    }

    /**
     * Future installments (dated in the open or later invoices) move with the new settings, so each one
     * stays in its own invoice, right after the previous installment.
     */
    private void rescheduleInstallments(CreditCard card, List<Step> chain, Long userId, LocalDate lastClosing) {
        java.util.Set<Long> groups = new java.util.LinkedHashSet<>();
        for (Transaction tx : transactionRepository.findCardPurchases(userId, card.getAccount().getId(), lastClosing, LocalDate.of(9999, 1, 1))) {
            if (tx.isInstallment() && tx.getStatus() != TransactionStatus.CANCELED) groups.add(tx.getInstallmentPurchase().getId());
        }
        for (Long groupId : groups) {
            List<Transaction> parcels = transactionRepository.findInstallments(groupId).stream()
                    .filter(tx -> tx.getStatus() != TransactionStatus.CANCELED)
                    .toList();
            if (parcels.isEmpty()) continue;
            LocalDate purchaseDate = parcels.get(0).getInstallmentPurchase().getPurchaseDate();
            Step step = locate(card, chain, purchaseDate);
            int number = 1;
            for (Transaction parcel : parcels) {
                while (number < parcel.getInstallmentNumber()) {
                    step = forward(card, step);
                    number++;
                }
                if (!parcel.getReferenceDate().isBefore(lastClosing)) {
                    LocalDate date = installmentDate(purchaseDate, number, step.toCycle());
                    if (!date.equals(parcel.getReferenceDate())) {
                        // O estorno lançado na fatura da própria parcela (#183) muda junto, para ela continuar zerada.
                        for (Transaction refund : transactionRepository.findActiveRefunds(parcel.getId())) {
                            if (refund.getReferenceDate().equals(parcel.getReferenceDate())) {
                                refund.setReferenceDate(date);
                                refund.setPaymentDate(date);
                                transactionRepository.save(refund);
                            }
                        }
                        parcel.setReferenceDate(date);
                        transactionRepository.save(parcel);
                    }
                }
            }
        }
        transactionRepository.flush();
    }

    /** Removes the card's invoices and payments; used before deleting a card that never had purchases. */
    @Transactional
    public void deleteAllForCard(CreditCard card) {
        List<CardInvoice> invoices = invoiceRepository.findByCardIdOrdered(card.getId());
        for (CardInvoice invoice : invoices) {
            paymentRepository.deleteAll(paymentRepository.findByInvoiceId(invoice.getId()));
        }
        invoiceRepository.deleteAll(invoices);
        invoiceRepository.flush();
    }

    // ===== Invoices API =====

    @Transactional
    public List<InvoiceResponseDTO> listInvoices(Long accountId, Long userId) {
        CreditCard card = findOwnedCard(accountId, userId);
        LocalDate today = today();
        LocalDate first = invoiceRepository.findFirstPurchaseDate(userId, accountId);
        List<Step> chain = prepare(card, first != null && first.isBefore(today) ? first : today);

        List<Step> steps = new ArrayList<>(chain.size() > HISTORY_LIMIT ? chain.subList(chain.size() - HISTORY_LIMIT, chain.size()) : chain);
        Step next = chain.get(chain.size() - 1);
        // Faturas futuras só até a da última compra ou parcela lançada (#157): sem faturas vazias no fim da lista
        LocalDate last = invoiceRepository.findLastPurchaseDate(userId, accountId);
        for (int i = 0; i < UPCOMING_LIMIT && last != null && !last.isBefore(next.closing()); i++) {
            next = forward(card, next);
            steps.add(next);
        }
        Map<YearMonth, InvoiceResponseDTO> byMonth = new java.util.HashMap<>();
        for (InvoiceResponseDTO invoice : walk(card, chain, steps.get(steps.size() - 1), today)) {
            byMonth.put(YearMonth.parse(invoice.dueMonth()), invoice);
        }
        return steps.stream().map(step -> byMonth.get(step.dueMonth())).toList();
    }

    @Transactional
    public InvoiceDetailResponseDTO findInvoice(Long accountId, String dueMonth, Long userId) {
        CreditCard card = findOwnedCard(accountId, userId);
        Step step = findStep(card, dueMonth);
        List<Transaction> cyclePurchases = transactionRepository
                .findCardPurchases(userId, accountId, step.from(), step.closing()).stream()
                .filter(tx -> tx.getStatus() != TransactionStatus.CANCELED && tx.getType() == TransactionType.EXPENSE)
                .toList();
        Map<Long, BigDecimal> refunded = transactionRepository.refundTotals(cyclePurchases);
        List<TransactionResponseDTO> purchases = cyclePurchases.stream()
                .filter(tx -> !tx.isPlanned())
                .map(tx -> TransactionResponseDTO.fromEntity(tx, refunded.get(tx.getId())))
                .toList();
        List<TransactionResponseDTO> planned = cyclePurchases.stream()
                .filter(Transaction::isPlanned)
                .map(TransactionResponseDTO::fromEntity)
                .toList();
        List<InvoicePaymentDTO> payments = step.id() == null ? List.of()
                : paymentRepository.findByInvoiceId(step.id()).stream().map(InvoicePaymentDTO::from).toList();
        return new InvoiceDetailResponseDTO(responseFor(card, step, today()), purchases, payments, planned);
    }

    /** Full, partial or early payment (decision 9). Never above what is left to pay. */
    @Transactional
    public InvoiceDetailResponseDTO pay(Long accountId, String dueMonth, InvoicePaymentRequestDTO request, User user) {
        CreditCard card = findOwnedCard(accountId, user.getId());
        Step step = findStep(card, dueMonth);
        if (step.id() == null) {
            throw new IllegalArgumentException("Esta fatura ainda não começou. Só dá para pagar a fatura atual ou as anteriores.");
        }
        LocalDate today = today();
        if (request.paymentDate().isAfter(today)) {
            throw new IllegalArgumentException("A data do pagamento não pode ser no futuro.");
        }
        BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        InvoiceResponseDTO invoice = responseFor(card, step, today);
        if (invoice.remainingAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Esta fatura não tem valor a pagar.");
        }
        if (amount.compareTo(invoice.remainingAmount()) > 0) {
            throw new IllegalArgumentException("O valor passa do que falta pagar (" + money(invoice.remainingAmount()) + ").");
        }
        paymentRepository.saveAndFlush(InvoicePayment.builder()
                .invoice(invoiceRepository.getReferenceById(step.id()))
                .user(user)
                .sourceAccount(resolveSourceAccount(request.sourceAccountId(), user.getId()))
                .amount(amount)
                .paymentDate(request.paymentDate())
                .build());
        log.info("Pagamento de {} registrado na fatura {} do cartão da conta {} pelo usuário {}", amount, dueMonth, accountId, user.getId());
        return findInvoice(accountId, dueMonth, user.getId());
    }

    /** A conta que paga a fatura: do usuário, ativa e que não seja cartão de crédito. */
    private com.nexofinance.backend.domain.account.FinancialAccount resolveSourceAccount(Long sourceAccountId, Long userId) {
        if (sourceAccountId == null) return null;
        var account = financialAccountRepository.findByIdAndUser_Id(sourceAccountId, userId)
                .orElseThrow(() -> new com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException(sourceAccountId));
        if (account.getType() == com.nexofinance.backend.domain.account.AccountType.CREDIT_CARD) {
            throw new IllegalArgumentException("A fatura não pode ser paga com um cartão de crédito. Escolha uma conta.");
        }
        if (!Boolean.TRUE.equals(account.getActive())) {
            throw new IllegalArgumentException("Esta conta está arquivada. Escolha uma conta ativa.");
        }
        return account;
    }

    @Transactional
    public void deletePayment(Long accountId, Long paymentId, Long userId) {
        findOwnedCard(accountId, userId);
        InvoicePayment payment = paymentRepository.findOwned(paymentId, userId, accountId)
                .orElseThrow(() -> new InvoiceNotFoundException("Pagamento não encontrado: " + paymentId));
        paymentRepository.delete(payment);
        paymentRepository.flush();
    }

    // ===== Chain =====

    /** Locks the card and saves the chain so that it covers {@code date} (never beyond today). */
    private List<Step> prepare(CreditCard card, LocalDate date) {
        creditCardRepository.lockById(card.getId());
        LocalDate today = today();
        LocalDate target = date.isAfter(today) ? today : date;

        List<Step> chain = new ArrayList<>(invoiceRepository.findByCardIdOrdered(card.getId()).stream().map(this::toStep).toList());
        if (chain.isEmpty()) {
            chain.add(save(card, initial(card, target)));
        }
        int guard = 0;
        while (target.isBefore(chain.get(0).from()) && guard++ < MAX_STEPS) {
            chain.add(0, save(card, backward(card, chain.get(0))));
        }
        while (!target.isBefore(chain.get(chain.size() - 1).closing()) && guard++ < MAX_STEPS) {
            chain.add(save(card, forward(card, chain.get(chain.size() - 1))));
        }
        return chain;
    }

    /** Saved cycle containing the date, or the forecast after the last saved one. */
    private Step locate(CreditCard card, List<Step> chain, LocalDate date) {
        for (Step step : chain) {
            if (step.contains(date)) return step;
        }
        Step step = chain.get(chain.size() - 1);
        if (date.isBefore(chain.get(0).from())) {
            step = chain.get(0);
            for (int i = 0; i < MAX_STEPS && date.isBefore(step.from()); i++) step = backward(card, step);
            return step;
        }
        for (int i = 0; i < MAX_STEPS && !date.isBefore(step.closing()); i++) step = forward(card, step);
        return step;
    }

    private Step findStep(CreditCard card, String dueMonth) {
        YearMonth month;
        try {
            month = YearMonth.parse(dueMonth);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("O mês da fatura deve estar no formato YYYY-MM");
        }
        List<Step> chain = prepare(card, today());
        for (Step step : chain) {
            if (step.dueMonth().equals(month)) return step;
        }
        Step step = chain.get(chain.size() - 1);
        for (int i = 0; i < 24 && step.dueMonth().isBefore(month); i++) {
            step = forward(card, step);
            if (step.dueMonth().equals(month)) return step;
        }
        throw new InvoiceNotFoundException("Fatura não encontrada: " + dueMonth);
    }

    private Step initial(CreditCard card, LocalDate date) {
        BillingCycle cycle = calculator.cycleFor(date, card.getDueDay(), card.getClosingDaysBeforeDue());
        YearMonth dueMonth = YearMonth.from(cycle.dueDate());
        if (calculator.dueDate(dueMonth.minusMonths(1), card.getDueDay()).equals(cycle.dueDate())) {
            dueMonth = dueMonth.minusMonths(1);
        }
        return new Step(null, dueMonth, cycle.purchasesFrom(), cycle.closingDate(), cycle.dueDate());
    }

    /** Next cycle with the current settings, starting on the previous closing date. */
    private Step forward(CreditCard card, Step previous) {
        YearMonth dueMonth = previous.dueMonth().plusMonths(1);
        LocalDate due = calculator.dueDate(dueMonth, card.getDueDay());
        LocalDate closing = due.minusDays(card.getClosingDaysBeforeDue());
        // A shorter lead time after a settings change could close before the previous one: skip that month
        while (!closing.isAfter(previous.closing())) {
            dueMonth = dueMonth.plusMonths(1);
            due = calculator.dueDate(dueMonth, card.getDueDay());
            closing = due.minusDays(card.getClosingDaysBeforeDue());
        }
        return new Step(null, dueMonth, previous.closing(), closing, due);
    }

    /** Previous cycle with the current settings, closing on the next cycle's first day. */
    private Step backward(CreditCard card, Step next) {
        YearMonth dueMonth = next.dueMonth().minusMonths(1);
        LocalDate due = calculator.dueDate(dueMonth, card.getDueDay());
        LocalDate from = calculator.closingDate(dueMonth.minusMonths(1), card.getDueDay(), card.getClosingDaysBeforeDue());
        if (!from.isBefore(next.from())) {
            from = next.from().minusMonths(1);
        }
        return new Step(null, dueMonth, from, next.from(), due.isBefore(next.from()) ? next.from() : due);
    }

    /**
     * A fatura aberta (a última da cadeia) com a configuração de {@code settings}: começa no mesmo dia e fecha no
     * primeiro fechamento novo depois de hoje, então o ciclo pode ficar mais curto ou mais longo (#184).
     */
    private Step reopened(CreditCard settings, List<Step> chain, LocalDate today) {
        Step open = chain.get(chain.size() - 1);
        int dueDay = settings.getDueDay();
        int closingDays = settings.getClosingDaysBeforeDue();
        if (chain.size() == 1) {
            Step fresh = initial(settings, today);
            return new Step(open.id(), fresh.dueMonth(), open.from(), fresh.closing(), fresh.due());
        }
        YearMonth dueMonth = chain.get(chain.size() - 2).dueMonth().plusMonths(1);
        LocalDate closing = calculator.closingDate(dueMonth, dueDay, closingDays);
        for (int i = 0; i < MAX_STEPS && !closing.isAfter(today); i++) {
            dueMonth = dueMonth.plusMonths(1);
            closing = calculator.closingDate(dueMonth, dueDay, closingDays);
        }
        return new Step(open.id(), dueMonth, open.from(), closing, calculator.dueDate(dueMonth, dueDay));
    }

    /** A fatura tem compra, estorno ou pagamento. */
    private boolean hasActivity(CreditCard card, Step step) {
        Long userId = card.getAccount().getUser().getId();
        Long accountId = card.getAccount().getId();
        if (invoiceRepository.countPurchases(userId, accountId, step.from(), step.closing()) > 0) return true;
        if (scale(invoiceRepository.sumPurchases(userId, accountId, step.from(), step.closing())).signum() != 0) return true;
        return step.id() != null && scale(paymentRepository.sumByInvoiceId(step.id())).signum() != 0;
    }

    private Step save(CreditCard card, Step step) {
        CardInvoice saved = invoiceRepository.save(CardInvoice.builder()
                .card(card)
                .user(card.getAccount().getUser())
                .dueMonth(step.dueMonth().toString())
                .purchasesFrom(step.from())
                .closingDate(step.closing())
                .dueDate(step.due())
                .planningMonth(YearMonth.from(step.closing()).toString())
                .build());
        return toStep(saved);
    }

    private Step toStep(CardInvoice invoice) {
        return new Step(invoice.getId(), YearMonth.parse(invoice.getDueMonth()), invoice.getPurchasesFrom(),
                invoice.getClosingDate(), invoice.getDueDate());
    }

    /**
     * Faturas em ordem, da primeira até {@code last}, cada uma com o crédito que sobrou das anteriores (#188):
     * o que se pagou a mais numa fatura desconta da seguinte, e o que ainda sobrar passa adiante.
     */
    private List<InvoiceResponseDTO> walk(CreditCard card, List<Step> chain, Step last, LocalDate today) {
        List<InvoiceResponseDTO> result = new ArrayList<>();
        BigDecimal credit = scale(BigDecimal.ZERO);
        Step step = null;
        for (int i = 0; i < chain.size() + MAX_STEPS; i++) {
            step = i < chain.size() ? chain.get(i) : forward(card, step);
            if (step.closing().isAfter(last.closing())) break;
            InvoiceResponseDTO invoice = toResponse(card, step, today, credit);
            result.add(invoice);
            credit = invoice.creditLeft();
            if (!step.closing().isBefore(last.closing())) break;
        }
        return result;
    }

    /** Uma fatura com o crédito que chega das anteriores (#188). */
    private InvoiceResponseDTO responseFor(CreditCard card, Step step, LocalDate today) {
        List<Step> chain = prepare(card, today);
        List<InvoiceResponseDTO> all = walk(card, chain, step, today);
        return all.get(all.size() - 1);
    }

    private InvoiceResponseDTO toResponse(CreditCard card, Step step, LocalDate today, BigDecimal creditIn) {
        Long userId = card.getAccount().getUser().getId();
        Long accountId = card.getAccount().getId();
        BigDecimal total = scale(invoiceRepository.sumPurchases(userId, accountId, step.from(), step.closing()));
        long count = invoiceRepository.countPurchases(userId, accountId, step.from(), step.closing());
        BigDecimal paid = step.id() == null ? scale(BigDecimal.ZERO) : scale(paymentRepository.sumByInvoiceId(step.id()));
        BigDecimal due = total.subtract(paid).max(BigDecimal.ZERO);
        BigDecimal previousCredit = creditIn.min(due);
        BigDecimal remaining = due.subtract(previousCredit);
        BigDecimal creditLeft = creditIn.add(paid).subtract(total).max(BigDecimal.ZERO);

        boolean closed = !today.isBefore(step.closing());
        InvoiceStatus status = !closed ? InvoiceStatus.OPEN
                : remaining.compareTo(BigDecimal.ZERO) <= 0 ? InvoiceStatus.PAID : InvoiceStatus.CLOSED;
        boolean upcoming = today.isBefore(step.from());
        BillingCycle cycle = step.toCycle();
        return new InvoiceResponseDTO(step.id(), step.dueMonth().toString(), cycle.purchasesFrom(), cycle.purchasesUntil(),
                cycle.closingDate(), cycle.dueDate(), cycle.planningMonth().toString(), total, paid, remaining, count, status,
                step.contains(today), upcoming, status == InvoiceStatus.CLOSED && today.isAfter(step.due()),
                scale(previousCredit), scale(creditLeft));
    }

    private CreditCard findOwnedCard(Long accountId, Long userId) {
        return creditCardRepository.findByAccountIdAndUserId(accountId, userId)
                .orElseThrow(() -> new CreditCardNotFoundException(accountId));
    }

    private BigDecimal scale(BigDecimal value) {
        return Objects.requireNonNullElse(value, BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private String money(BigDecimal value) {
        return NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR")).format(value).replace('\u00a0', ' ');
    }

    /** Hoje no fuso das faturas. */
    public LocalDate billingToday() {
        return today();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BILLING_ZONE));
    }
}
