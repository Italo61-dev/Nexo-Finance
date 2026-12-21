package com.nexofinance.backend.domain.account;

import com.nexofinance.backend.domain.account.dto.FinancialAccountRequestDTO;
import com.nexofinance.backend.domain.card.CreditCardRepository;
import com.nexofinance.backend.domain.account.dto.FinancialAccountResponseDTO;
import com.nexofinance.backend.domain.account.exception.FinancialAccountAlreadyExistsException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountInUseException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class FinancialAccountService {

    private final FinancialAccountRepository financialAccountRepository;
    private final CreditCardRepository creditCardRepository;
    private final com.nexofinance.backend.domain.card.InvoiceService invoiceService;

    @Transactional(readOnly = true)
    public List<FinancialAccountResponseDTO> listAccounts(Long userId, boolean includeInactiveAccounts) {
        List<FinancialAccount> accounts = includeInactiveAccounts
                ? financialAccountRepository.findAllByUserIdOrderByName(userId)
                : financialAccountRepository.findActiveByUserIdOrderByName(userId);
        return accounts.stream().map(FinancialAccountResponseDTO::fromEntity).toList();
    }

    @Transactional(readOnly = true)
    public FinancialAccountResponseDTO findById(Long id, Long userId) {
        FinancialAccount account = findAccountForUser(id, userId);
        return FinancialAccountResponseDTO.fromEntity(account);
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
                .active(true)
                .build();
        FinancialAccount saved = financialAccountRepository.save(account);
        log.info("Conta financeira ID {} criada para usuário {}", saved.getId(), user.getId());
        return FinancialAccountResponseDTO.fromEntity(saved);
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

        account.setName(name);
        account.setInstitution(normalizeInstitution(request.institution()));
        account.setType(request.type());
        FinancialAccount updated = financialAccountRepository.saveAndFlush(account);
        log.info("Conta financeira ID {} atualizada pelo usuário {}", id, userId);
        return FinancialAccountResponseDTO.fromEntity(updated);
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
        return FinancialAccountResponseDTO.fromEntity(reactivated);
    }

    @Transactional
    public void deleteAccountPermanently(Long id, Long userId) {
        FinancialAccount account = financialAccountRepository.findByIdAndUserIdForUpdate(id, userId)
                .orElseThrow(() -> new FinancialAccountNotFoundException(id));

        if (financialAccountRepository.isReferencedByTransactions(id)) {
            throw new FinancialAccountInUseException(
                    "Esta conta já foi usada em lançamentos e não pode ser excluída. Arquive-a para preservar o histórico.");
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
}
