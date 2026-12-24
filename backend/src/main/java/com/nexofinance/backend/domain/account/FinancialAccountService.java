package com.nexofinance.backend.domain.account;

import com.nexofinance.backend.domain.account.dto.FinancialAccountRequestDTO;
import com.nexofinance.backend.domain.card.CreditCardRepository;
import com.nexofinance.backend.domain.account.dto.FinancialAccountResponseDTO;
import com.nexofinance.backend.domain.account.exception.FinancialAccountAlreadyExistsException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountInUseException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.pot.AccountPotRepository;
import com.nexofinance.backend.domain.pot.dto.PotResponseDTO;
import com.nexofinance.backend.domain.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class FinancialAccountService {

    private final FinancialAccountRepository financialAccountRepository;
    private final CreditCardRepository creditCardRepository;
    private final com.nexofinance.backend.domain.card.InvoiceService invoiceService;
    private final AccountPotRepository potRepository;

    @Transactional(readOnly = true)
    public List<FinancialAccountResponseDTO> listAccounts(Long userId, boolean includeInactiveAccounts) {
        List<FinancialAccount> accounts = includeInactiveAccounts
                ? financialAccountRepository.findAllByUserIdOrderByName(userId)
                : financialAccountRepository.findActiveByUserIdOrderByName(userId);
        java.util.Map<Long, java.math.BigDecimal> movements = movements(userId);
        java.util.Map<Long, List<PotResponseDTO>> pots = potRepository.findAllOfUser(userId).stream()
                .collect(Collectors.groupingBy(pot -> pot.getAccount().getId(), Collectors.mapping(PotResponseDTO::from, Collectors.toList())));
        return accounts.stream()
                .map(account -> FinancialAccountResponseDTO.fromEntity(account, movements.get(account.getId()),
                        pots.getOrDefault(account.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public FinancialAccountResponseDTO findById(Long id, Long userId) {
        FinancialAccount account = findAccountForUser(id, userId);
        return withBalance(account);
    }

    /**
     * Ajustar saldo (#126): a pessoa diz quanto tem hoje e o saldo inicial vira o que falta para bater,
     * sem criar lançamento. Os lançamentos pagos depois continuam somando e subtraindo.
     */
    @Transactional
    public FinancialAccountResponseDTO adjustBalance(Long id, java.math.BigDecimal currentBalance, Long userId) {
        FinancialAccount account = financialAccountRepository.findByIdAndUserIdForUpdate(id, userId)
                .orElseThrow(() -> new FinancialAccountNotFoundException(id));
        if (account.getType() == AccountType.CREDIT_CARD) {
            throw new IllegalArgumentException("Cartão de crédito não tem saldo; ele mostra o limite disponível.");
        }
        java.math.BigDecimal movement = movements(userId).getOrDefault(id, java.math.BigDecimal.ZERO);
        account.setInitialBalance(currentBalance.setScale(2, java.math.RoundingMode.HALF_UP).subtract(movement));
        FinancialAccount saved = financialAccountRepository.saveAndFlush(account);
        log.info("Saldo da conta ID {} ajustado pelo usuário {}", id, userId);
        return FinancialAccountResponseDTO.fromEntity(saved, movement, pots(id));
    }

    private FinancialAccountResponseDTO withBalance(FinancialAccount account) {
        return FinancialAccountResponseDTO.fromEntity(account, movements(account.getUser().getId()).get(account.getId()), pots(account.getId()));
    }

    private List<PotResponseDTO> pots(Long accountId) {
        return potRepository.findAllOfAccount(accountId).stream().map(PotResponseDTO::from).toList();
    }

    private java.util.Map<Long, java.math.BigDecimal> movements(Long userId) {
        java.util.Map<Long, java.math.BigDecimal> map = new java.util.HashMap<>();
        for (FinancialAccountRepository.MovementRow row : financialAccountRepository.findMovements(userId)) {
            map.put(row.getAccountId(), row.getMovement());
        }
        return map;
    }

    @Transactional
    public FinancialAccountResponseDTO createAccount(FinancialAccountRequestDTO request, User user) {
        String name = normalizeName(request.name());
        if (financialAccountRepository.existsByUserIdAndNameIgnoreCase(user.getId(), name)) {
            throw new FinancialAccountAlreadyExistsException(name);
        }

        FinancialAccount account = FinancialAccount.builder()
                .user(user)
                .name(name)
                .institution(normalizeInstitution(request.institution()))
                .type(request.type())
                .initialBalance(initialBalanceFor(request))
                .active(true)
                .build();
        FinancialAccount saved = financialAccountRepository.save(account);
        log.info("Conta financeira ID {} criada para usuário {}", saved.getId(), user.getId());
        return FinancialAccountResponseDTO.fromEntity(saved, java.math.BigDecimal.ZERO, List.of());
    }

    @Transactional
    public FinancialAccountResponseDTO updateAccount(Long id, FinancialAccountRequestDTO request, Long userId) {
        FinancialAccount account = findAccountForUser(id, userId);
        String name = normalizeName(request.name());

        if (financialAccountRepository.existsByUserIdAndNameIgnoreCaseAndIdNot(userId, name, id)) {
            throw new FinancialAccountAlreadyExistsException(name);
        }

        if (account.getType() != request.type() && creditCardRepository.existsByAccount_Id(id)) {
            throw new IllegalArgumentException("Esta conta tem dados de cartão de crédito e não pode mudar de tipo.");
        }

        if (request.type() == AccountType.CREDIT_CARD && potRepository.existsByAccount_Id(id)) {
            throw new IllegalArgumentException("Esta conta tem cofrinhos e não pode virar cartão de crédito.");
        }

        account.setName(name);
        account.setInstitution(normalizeInstitution(request.institution()));
        account.setType(request.type());
        FinancialAccount updated = financialAccountRepository.saveAndFlush(account);
        log.info("Conta financeira ID {} atualizada pelo usuário {}", id, userId);
        return withBalance(updated);
    }

    @Transactional
    public void deactivateAccount(Long id, Long userId) {
        FinancialAccount account = findAccountForUser(id, userId);
        account.setActive(false);
        financialAccountRepository.save(account);
        log.info("Conta financeira ID {} desativada logicamente pelo usuário {}", id, userId);
    }

    @Transactional
    public FinancialAccountResponseDTO reactivateAccount(Long id, Long userId) {
        FinancialAccount account = findAccountForUser(id, userId);
        account.setActive(true);
        FinancialAccount reactivated = financialAccountRepository.saveAndFlush(account);
        log.info("Conta financeira ID {} reativada pelo usuário {}", id, userId);
        return withBalance(reactivated);
    }

    @Transactional
    public void deleteAccountPermanently(Long id, Long userId) {
        FinancialAccount account = financialAccountRepository.findByIdAndUserIdForUpdate(id, userId)
                .orElseThrow(() -> new FinancialAccountNotFoundException(id));

        if (financialAccountRepository.isReferencedByTransactions(id)) {
            throw new FinancialAccountInUseException(
                    "Esta conta já foi usada em lançamentos e não pode ser excluída. Arquive-a para preservar o histórico.");
        }

        if (potRepository.existsByAccount_Id(id)) {
            throw new FinancialAccountInUseException(
                    "Esta conta tem cofrinhos e não pode ser excluída. Exclua os cofrinhos antes ou arquive a conta.");
        }

        try {
            creditCardRepository.findByAccountIdAndUserId(id, userId).ifPresent(card -> {
                invoiceService.deleteAllForCard(card);
                creditCardRepository.delete(card);
            });
            financialAccountRepository.delete(account);
            financialAccountRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new FinancialAccountInUseException(
                    "Esta conta passou a ser usada e não pode mais ser excluída. Arquive-a para preservar o histórico.");
        }
        log.info("Conta financeira ID {} excluída definitivamente pelo usuário {}", id, userId);
    }

    private FinancialAccount findAccountForUser(Long id, Long userId) {
        return financialAccountRepository.findByIdAndUser_Id(id, userId)
                .orElseThrow(() -> new FinancialAccountNotFoundException(id));
    }

    private String normalizeName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("O nome da conta não pode estar em branco");
        }
        return name.trim();
    }

    private String normalizeInstitution(String institution) {
        return institution == null || institution.isBlank() ? null : institution.trim();
    }

    /** Ao criar, o saldo de hoje vira o saldo inicial (ainda não há lançamentos). Cartão não tem saldo. */
    private static java.math.BigDecimal initialBalanceFor(FinancialAccountRequestDTO request) {
        if (request.currentBalance() == null) return java.math.BigDecimal.ZERO;
        if (request.type() == AccountType.CREDIT_CARD) {
            throw new IllegalArgumentException("Cartão de crédito não tem saldo; ele mostra o limite disponível.");
        }
        return request.currentBalance().setScale(2, java.math.RoundingMode.HALF_UP);
    }
}
