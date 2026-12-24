package com.nexofinance.backend.domain.pot;

import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccount;
import com.nexofinance.backend.domain.account.FinancialAccountRepository;
import com.nexofinance.backend.domain.account.FinancialAccountService;
import com.nexofinance.backend.domain.account.dto.FinancialAccountResponseDTO;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.card.InvoiceService;
import com.nexofinance.backend.domain.pot.dto.PotCreateRequestDTO;
import com.nexofinance.backend.domain.pot.dto.PotMovementRequestDTO;
import com.nexofinance.backend.domain.pot.dto.PotMovementResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * Cofrinhos dentro de uma conta (#177). O saldo da conta inclui os cofrinhos; o disponível é o que sobra fora deles.
 * Guardar e resgatar só mudam essa divisão: não são gasto nem receita e não entram em tetos.
 *
 * <p>Toda mudança trava a conta antes, para dois pedidos ao mesmo tempo não guardarem o mesmo dinheiro.
 * As respostas trazem a conta inteira, já com o saldo e os cofrinhos atualizados.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountPotService {

    private final AccountPotRepository potRepository;
    private final PotMovementRepository movementRepository;
    private final FinancialAccountRepository accountRepository;
    private final FinancialAccountService accountService;
    private final InvoiceService invoiceService;

    @Transactional
    public FinancialAccountResponseDTO create(Long accountId, PotCreateRequestDTO request, Long userId) {
        FinancialAccount account = lockActiveAccount(accountId, userId);
        String name = availableName(accountId, request.name(), null);
        BigDecimal amount = request.initialAmount() == null ? BigDecimal.ZERO : money(request.initialAmount());

        if (amount.signum() > 0) {
            if (Boolean.FALSE.equals(request.alreadyInBalance())) {
                account.setInitialBalance(account.getInitialBalance().add(amount));
                accountRepository.saveAndFlush(account);
            } else {
                requireAvailable(accountId, userId, amount);
            }
        }
        AccountPot pot = potRepository.saveAndFlush(AccountPot.builder().account(account).name(name).balance(amount).build());
        if (amount.signum() > 0) {
            saveMovement(pot, PotMovementType.DEPOSIT, amount, invoiceService.billingToday());
        }
        log.info("Cofrinho ID {} criado na conta ID {} pelo usuário {}", pot.getId(), accountId, userId);
        return accountService.findById(accountId, userId);
    }

    @Transactional
    public FinancialAccountResponseDTO rename(Long accountId, Long potId, String newName, Long userId) {
        lockActiveAccount(accountId, userId);
        AccountPot pot = findPot(accountId, potId, userId);
        pot.setName(availableName(accountId, newName, potId));
        potRepository.saveAndFlush(pot);
        return accountService.findById(accountId, userId);
    }

    @Transactional
    public FinancialAccountResponseDTO move(Long accountId, Long potId, PotMovementRequestDTO request, Long userId) {
        lockActiveAccount(accountId, userId);
        AccountPot pot = findPot(accountId, potId, userId);
        if (request.date().isAfter(invoiceService.billingToday())) {
            throw new IllegalArgumentException("A data não pode ser no futuro.");
        }
        BigDecimal amount = money(request.amount());
        if (request.type() == PotMovementType.DEPOSIT) {
            requireAvailable(accountId, userId, amount);
            pot.setBalance(pot.getBalance().add(amount));
        } else {
            if (amount.compareTo(pot.getBalance()) > 0) {
                throw new IllegalArgumentException("O cofrinho \"" + pot.getName() + "\" não tem esse valor para resgatar.");
            }
            pot.setBalance(pot.getBalance().subtract(amount));
        }
        potRepository.saveAndFlush(pot);
        saveMovement(pot, request.type(), amount, request.date());
        log.info("Cofrinho ID {} movimentado ({}) pelo usuário {}", potId, request.type(), userId);
        return accountService.findById(accountId, userId);
    }

    /** O dinheiro do cofrinho volta sozinho para o disponível: o saldo da conta não muda. */
    @Transactional
    public FinancialAccountResponseDTO delete(Long accountId, Long potId, Long userId) {
        lockActiveAccount(accountId, userId);
        potRepository.delete(findPot(accountId, potId, userId));
        potRepository.flush();
        log.info("Cofrinho ID {} excluído pelo usuário {}", potId, userId);
        return accountService.findById(accountId, userId);
    }

    @Transactional(readOnly = true)
    public List<PotMovementResponseDTO> movements(Long accountId, Long potId, Long userId) {
        return movementRepository.findTop50ByPot_IdOrderByMovementDateDescIdDesc(findPot(accountId, potId, userId).getId()).stream()
                .map(PotMovementResponseDTO::from)
                .toList();
    }

    private void saveMovement(AccountPot pot, PotMovementType type, BigDecimal amount, LocalDate date) {
        movementRepository.saveAndFlush(PotMovement.builder().pot(pot).type(type).amount(amount).movementDate(date).build());
    }

    private void requireAvailable(Long accountId, Long userId, BigDecimal amount) {
        if (amount.compareTo(accountService.findById(accountId, userId).availableBalance()) > 0) {
            throw new IllegalArgumentException("A conta não tem esse valor disponível para guardar. Se o saldo do app estiver diferente do banco, ajuste o saldo antes.");
        }
    }

    private FinancialAccount lockActiveAccount(Long accountId, Long userId) {
        FinancialAccount account = accountRepository.findByIdAndUserIdForUpdate(accountId, userId)
                .orElseThrow(() -> new FinancialAccountNotFoundException(accountId));
        if (account.getType() == AccountType.CREDIT_CARD) {
            throw new IllegalArgumentException("Cartão de crédito não tem cofrinho.");
        }
        if (!Boolean.TRUE.equals(account.getActive())) {
            throw new IllegalArgumentException("Esta conta está arquivada. Restaure a conta para mexer nos cofrinhos.");
        }
        return account;
    }

    private AccountPot findPot(Long accountId, Long potId, Long userId) {
        return potRepository.findOwned(potId, accountId, userId).orElseThrow(() -> new PotNotFoundException(potId));
    }

    private String availableName(Long accountId, String requested, Long currentPotId) {
        String name = requested.trim();
        boolean taken = potRepository.findAllOfAccount(accountId).stream()
                .anyMatch(p -> !p.getId().equals(currentPotId) && p.getName().equalsIgnoreCase(name));
        if (taken) {
            throw new IllegalArgumentException("Esta conta já tem um cofrinho chamado \"" + name + "\".");
        }
        return name;
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
