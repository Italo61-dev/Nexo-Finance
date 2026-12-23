package com.nexofinance.backend.domain.transaction.dto;

import com.nexofinance.backend.domain.transaction.TransactionStatus;
import com.nexofinance.backend.domain.transaction.TransactionType;

public record TransactionFilterRequestDTO(
        String month,
        TransactionType type,
        Long categoryId,
        Long financialAccountId,
        TransactionStatus status
) {
}
