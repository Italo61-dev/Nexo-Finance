package com.nexofinance.backend.domain.card;

import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccount;
import com.nexofinance.backend.domain.account.FinancialAccountRepository;
import com.nexofinance.backend.domain.account.exception.FinancialAccountAlreadyExistsException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.card.dto.BillingCycleDTO;
import com.nexofinance.backend.domain.card.dto.CreditCardRequestDTO;
import com.nexofinance.backend.domain.card.dto.CreditCardResponseDTO;
import com.nexofinance.backend.domain.card.exception.CreditCardNotFoundException;
import com.nexofinance.backend.domain.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CreditCardService {

    /** Billing dates follow the Brazilian calendar, regardless of the server time zone. */
    private static final ZoneId BILLING_ZONE = ZoneId.of("America/Sao_Paulo");

    private final CreditCardRepository creditCardRepository;
    private final FinancialAccountRepository financialAccountRepository;
    private final BillingCycleCalculator billingCycleCalculator;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<CreditCardResponseDTO> listCards(Long userId, boolean includeArchived) {
        LocalDate today = today();
        return creditCardRepository.findByUserId(userId, includeArchived).stream()
                .map(card -> toResponse(card, today))
                .toList();
    }

    @Transactional(readOnly = true)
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
        CreditCard saved = creditCardRepository.save(card);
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
        applyCardData(card, request);
        CreditCard saved = creditCardRepository.saveAndFlush(card);
        log.info("Cartão de crédito da conta ID {} atualizado pelo usuário {}", accountId, userId);
        return toResponse(saved, today());
    }

    @Transactional(readOnly = true)
    public List<BillingCycleDTO> listCycles(Long accountId, Long userId, int count) {
        CreditCard card = findOwnedCard(accountId, userId);
        return billingCycleCalculator.cycles(today(), card.getDueDay(), card.getClosingDaysBeforeDue(), count).stream()
                .map(BillingCycleDTO::from)
                .toList();
    }

    /** Invoice that a purchase made on {@code purchaseDate} with this card falls into. */
    @Transactional(readOnly = true)
    public BillingCycleDTO cycleForPurchase(Long accountId, Long userId, LocalDate purchaseDate) {
        CreditCard card = findOwnedCard(accountId, userId);
        LocalDate date = purchaseDate != null ? purchaseDate : today();
        return BillingCycleDTO.from(billingCycleCalculator.cycleFor(date, card.getDueDay(), card.getClosingDaysBeforeDue()));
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
        BillingCycle open = billingCycleCalculator.cycleFor(today, card.getDueDay(), card.getClosingDaysBeforeDue());
        return CreditCardResponseDTO.from(card, BillingCycleDTO.from(open));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BILLING_ZONE));
    }
}
