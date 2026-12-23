package com.nexofinance.backend.domain.transfer;

import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccount;
import com.nexofinance.backend.domain.account.FinancialAccountRepository;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.card.InvoiceService;
import com.nexofinance.backend.domain.transfer.dto.AccountTransferRequestDTO;
import com.nexofinance.backend.domain.transfer.dto.AccountTransferResponseDTO;
import com.nexofinance.backend.domain.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;

/**
 * Transferência entre contas (#127). Só mexe no saldo das duas contas: não entra nos totais do mês,
 * nos tetos nem nas faturas. Vale entre contas com saldo (cartão de crédito não).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountTransferService {

    private final AccountTransferRepository transferRepository;
    private final FinancialAccountRepository accountRepository;
    private final InvoiceService invoiceService;

    @Transactional(readOnly = true)
    public List<AccountTransferResponseDTO> listMonth(Long userId, String month) {
        YearMonth period = month == null || month.isBlank() ? YearMonth.from(invoiceService.billingToday()) : parseMonth(month);
        return transferRepository.findInPeriod(userId, period.atDay(1), period.plusMonths(1).atDay(1)).stream()
                .map(AccountTransferResponseDTO::from)
                .toList();
    }

    @Transactional
    public AccountTransferResponseDTO create(AccountTransferRequestDTO request, User user) {
        AccountTransfer transfer = AccountTransfer.builder().user(user).build();
        apply(transfer, request, user.getId(), null);
        AccountTransfer saved = transferRepository.saveAndFlush(transfer);
        log.info("Transferência ID {} criada pelo usuário {}", saved.getId(), user.getId());
        return AccountTransferResponseDTO.from(saved);
    }

    @Transactional
    public AccountTransferResponseDTO update(Long id, AccountTransferRequestDTO request, Long userId) {
        AccountTransfer transfer = transferRepository.findOwned(id, userId).orElseThrow(() -> new TransferNotFoundException(id));
        apply(transfer, request, userId, transfer);
        AccountTransfer saved = transferRepository.saveAndFlush(transfer);
        log.info("Transferência ID {} atualizada pelo usuário {}", id, userId);
        return AccountTransferResponseDTO.from(saved);
    }

    @Transactional
    public void delete(Long id, Long userId) {
        AccountTransfer transfer = transferRepository.findOwned(id, userId).orElseThrow(() -> new TransferNotFoundException(id));
        transferRepository.delete(transfer);
        transferRepository.flush();
        log.info("Transferência ID {} excluída pelo usuário {}", id, userId);
    }

    private void apply(AccountTransfer transfer, AccountTransferRequestDTO request, Long userId, AccountTransfer current) {
        if (Objects.equals(request.fromAccountId(), request.toAccountId())) {
            throw new IllegalArgumentException("Escolha contas diferentes para a origem e o destino.");
        }
        if (request.transferDate().isAfter(invoiceService.billingToday())) {
            throw new IllegalArgumentException("A data da transferência não pode ser no futuro.");
        }
        FinancialAccount from = resolve(request.fromAccountId(), userId, current != null ? current.getFromAccount() : null);
        FinancialAccount to = resolve(request.toAccountId(), userId, current != null ? current.getToAccount() : null);
        String description = request.description() == null || request.description().isBlank() ? null : request.description().trim();

        transfer.setFromAccount(from);
        transfer.setToAccount(to);
        transfer.setAmount(request.amount().setScale(2, RoundingMode.HALF_UP));
        transfer.setTransferDate(request.transferDate());
        transfer.setDescription(description);
    }

    /** Conta do usuário, que não seja cartão. Arquivada só vale se já era a conta desta transferência. */
    private FinancialAccount resolve(Long accountId, Long userId, FinancialAccount keep) {
        FinancialAccount account = accountRepository.findByIdAndUser_Id(accountId, userId)
                .orElseThrow(() -> new FinancialAccountNotFoundException(accountId));
        if (account.getType() == AccountType.CREDIT_CARD) {
            throw new IllegalArgumentException("Cartão de crédito não entra em transferência. Para pagar a fatura, use Pagar na fatura.");
        }
        boolean kept = keep != null && keep.getId().equals(account.getId());
        if (!Boolean.TRUE.equals(account.getActive()) && !kept) {
            throw new IllegalArgumentException("A conta \"" + account.getName() + "\" está arquivada. Escolha uma conta ativa.");
        }
        return account;
    }

    private static YearMonth parseMonth(String month) {
        try {
            return YearMonth.parse(month);
        } catch (java.time.format.DateTimeParseException exception) {
            throw new IllegalArgumentException("Mês inválido. Use o formato AAAA-MM.");
        }
    }
}
