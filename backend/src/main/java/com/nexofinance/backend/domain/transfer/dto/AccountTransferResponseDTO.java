package com.nexofinance.backend.domain.transfer.dto;

import com.nexofinance.backend.domain.transfer.AccountTransfer;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AccountTransferResponseDTO(
        Long id,
        Long fromAccountId,
        String fromAccountName,
        Long toAccountId,
        String toAccountName,
        BigDecimal amount,
        LocalDate transferDate,
        String description
) {
    public static AccountTransferResponseDTO from(AccountTransfer transfer) {
        return new AccountTransferResponseDTO(
                transfer.getId(),
                transfer.getFromAccount().getId(),
                transfer.getFromAccount().getName(),
                transfer.getToAccount().getId(),
                transfer.getToAccount().getName(),
                transfer.getAmount(),
                transfer.getTransferDate(),
                transfer.getDescription()
        );
    }
}
