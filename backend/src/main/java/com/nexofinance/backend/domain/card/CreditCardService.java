package com.nexofinance.backend.domain.card;

import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccount;
import com.nexofinance.backend.domain.account.FinancialAccountRepository;
import com.nexofinance.backend.domain.account.exception.FinancialAccountAlreadyExistsException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.card.dto.BillingCycleDTO;
import com.nexofinance.backend.domain.card.dto.CardSettingsPreviewDTO;
import com.nexofinance.backend.domain.card.dto.CreditCardRequestDTO;
import com.nexofinance.backend.domain.card.dto.CreditCardResponseDTO;
import com.nexofinance.backend.domain.card.exception.CreditCardNotFoundException;
import com.nexofinance.backend.domain.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class CreditCardService {

    /** Billing dates follow the Brazilian calendar, regardless of the server time zone. */
    private static final ZoneId BILLING_ZONE = ZoneId.of("America/Sao_Paulo");

    private final CreditCardRepository creditCardRepository;
    private final FinancialAccountRepository financialAccountRepository;
    private final BillingCycleCalculator billingCycleCalculator;
    private final InvoiceService invoiceService;
    private final Clock clock;

    @Transactional
    public List<CreditCardResponseDTO> listCards(Long userId, boolean includeArchived) {
        LocalDate today = today();
        java.util.Map<Long, BigDecimal> used = usedLimits(userId);
        return creditCardRepository.findByUserId(userId, includeArchived).stream()
                .map(card -> toResponse(card, today, used.get(card.getAccount().getId())))
                .toList();
    }

    @Transactional
    public CreditCardResponseDTO findCard(Long accountId, Long userId) {
        return toResponse(findOwnedCard(accountId, userId), today());
    }

    @Transactional
    public CreditCardResponseDTO createCard(CreditCardRequestDTO request, User user) {
        String name = request.name().trim();
        if (financialAccountRepository.existsByUserIdAndNameIgnoreCase(user.getId(), name)) {
            throw new FinancialAccountAlreadyExistsException(name);
        }

        FinancialAccount account = financialAccountRepository.save(FinancialAccount.builder()
                .user(user)
                .name(name)
                .institution(resolveBankName(request))
                .type(AccountType.CREDIT_CARD)
                .active(true)
                .build());

        CreditCard card = new CreditCard();
        card.setAccount(account);
        applyCardData(card, request);
        CreditCard saved = creditCardRepository.saveAndFlush(card);
        invoiceService.freezeOpenInvoice(saved);
        log.info("Cartão de crédito da conta ID {} criado para o usuário {}", account.getId(), user.getId());
        return toResponse(saved, today());
    }

    /**
     * Updates nickname, bank and cycle settings. Also completes a CREDIT_CARD account that has no card data yet
     * (for instance, one created during onboarding).
     */
    @Transactional
    public CreditCardResponseDTO updateCard(Long accountId, CreditCardRequestDTO request, Long userId) {
        FinancialAccount account = financialAccountRepository.findByIdAndUser_Id(accountId, userId)
                .orElseThrow(() -> new FinancialAccountNotFoundException(accountId));
        if (account.getType() != AccountType.CREDIT_CARD) {
            throw new IllegalArgumentException("Esta conta não é um cartão de crédito.");
        }

        String name = request.name().trim();
        if (financialAccountRepository.existsByUserIdAndNameIgnoreCaseAndIdNot(userId, name, accountId)) {
            throw new FinancialAccountAlreadyExistsException(name);
        }
        account.setName(name);
        account.setInstitution(resolveBankName(request));
        financialAccountRepository.save(account);

        CreditCard card = creditCardRepository.findByAccountIdAndUserId(accountId, userId).orElseGet(() -> {
            CreditCard created = new CreditCard();
            created.setAccount(account);
            return created;
        });
        // A fatura aberta com movimento guarda as datas atuais; a nova configuração vale a partir da seguinte
        // (#86, decisão 6). Sem movimento, ela já segue a nova (#184).
        boolean existing = card.getId() != null;
        boolean settingsChanged = existing && (!Objects.equals(card.getDueDay(), request.dueDay())
                || !Objects.equals(card.getClosingDaysBeforeDue(), request.closingDaysBeforeDue()));
        if (existing) {
            invoiceService.freezeOpenInvoice(card);
        }
        applyCardData(card, request);
        CreditCard saved = creditCardRepository.saveAndFlush(card);
        if (!existing) {
            invoiceService.freezeOpenInvoice(saved);
        } else if (settingsChanged) {
            invoiceService.applySettingsChange(saved);
        }
        log.info("Cartão de crédito da conta ID {} atualizado pelo usuário {}", accountId, userId);
        return toResponse(saved, today());
    }

    @Transactional
    public List<BillingCycleDTO> listCycles(Long accountId, Long userId, int count) {
        CreditCard card = findOwnedCard(accountId, userId);
        if (count < 1 || count > 24) {
            throw new IllegalArgumentException("A quantidade de faturas deve estar entre 1 e 24.");
        }
        return invoiceService.cycles(card, count).stream()
                .map(BillingCycleDTO::from)
                .toList();
    }

    /** Invoice that a purchase made on {@code purchaseDate} with this card falls into. */
    @Transactional
    public BillingCycleDTO cycleForPurchase(Long accountId, Long userId, LocalDate purchaseDate) {
        CreditCard card = findOwnedCard(accountId, userId);
        LocalDate date = purchaseDate != null ? purchaseDate : today();
        return BillingCycleDTO.from(invoiceService.cycleFor(card, date));
    }

    /** Faturas deste cartão com uma configuração ainda não salva, usadas na edição antes de salvar (#184). */
    @Transactional
    public CardSettingsPreviewDTO previewSettings(Long accountId, Long userId, int dueDay, int closingDaysBeforeDue, int count) {
        CreditCard card = findOwnedCard(accountId, userId);
        return invoiceService.previewSettings(card, dueDay, closingDaysBeforeDue, count);
    }

    /** Cycles for a configuration not saved yet, used by the registration flow before confirming. */
    public List<BillingCycleDTO> previewCycles(int dueDay, int closingDaysBeforeDue, int count) {
        return billingCycleCalculator.cycles(today(), dueDay, closingDaysBeforeDue, count).stream()
                .map(BillingCycleDTO::from)
                .toList();
    }

    private void applyCardData(CreditCard card, CreditCardRequestDTO request) {
        card.setBank(request.bank());
        card.setColor(request.bank() == CardBank.OTHER ? request.color() : null);
        card.setLastFourDigits(request.lastFourDigits());
        card.setCreditLimit(request.creditLimit());
        card.setDueDay(request.dueDay());
        card.setClosingDaysBeforeDue(request.closingDaysBeforeDue());
    }

    private String resolveBankName(CreditCardRequestDTO request) {
        if (request.bank() != CardBank.OTHER) {
            return request.bank().getDisplayName();
        }
        String other = request.otherBankName() == null ? "" : request.otherBankName().trim();
        if (other.isEmpty()) {
            throw new IllegalArgumentException("Informe o nome do banco.");
        }
        if (request.color() == null) {
            throw new IllegalArgumentException("Escolha a cor do cartão.");
        }
        return other;
    }

    private CreditCard findOwnedCard(Long accountId, Long userId) {
        return creditCardRepository.findByAccountIdAndUserId(accountId, userId)
                .orElseThrow(() -> new CreditCardNotFoundException(accountId));
    }

    private CreditCardResponseDTO toResponse(CreditCard card, LocalDate today) {
        return toResponse(card, today, usedLimits(card.getAccount().getUser().getId()).get(card.getAccount().getId()));
    }

    private CreditCardResponseDTO toResponse(CreditCard card, LocalDate today, BigDecimal used) {
        BillingCycle open = invoiceService.cycleFor(card, today);
        return CreditCardResponseDTO.from(card, BillingCycleDTO.from(open), invoiceService.nextInvoice(card), used);
    }

    private java.util.Map<Long, BigDecimal> usedLimits(Long userId) {
        java.util.Map<Long, BigDecimal> map = new java.util.HashMap<>();
        for (FinancialAccountRepository.UsedLimitRow row : financialAccountRepository.findUsedLimits(userId)) {
            map.put(row.getAccountId(), row.getUsed());
        }
        return map;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BILLING_ZONE));
    }
}
