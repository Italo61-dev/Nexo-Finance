package com.nexofinance.backend.domain.transaction.dto;

import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.transaction.Transaction;
import com.nexofinance.backend.domain.transaction.TransactionStatus;
import com.nexofinance.backend.domain.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record TransactionResponseDTO(
        Long id,
        Long userId,
        TransactionType type,
        String description,
        BigDecimal amount,
        LocalDate referenceDate,
        String planningMonth,
        LocalDate paymentDate,
        Long categoryId,
        String categoryName,
        Long subcategoryId,
        String subcategoryName,
        Long financialAccountId,
        String financialAccountName,
        PaymentMethod paymentMethod,
        TransactionStatus status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static TransactionResponseDTO fromEntity(Transaction transaction) {
        return new TransactionResponseDTO(
                transaction.getId(),
                transaction.getUser().getId(),
                transaction.getType(),
                transaction.getDescription(),
                transaction.getAmount(),
                transaction.getReferenceDate(),
                transaction.getPlanningMonth(),
                transaction.getPaymentDate(),
                transaction.getCategory().getId(),
                transaction.getCategory().getName(),
                transaction.getSubcategory() != null ? transaction.getSubcategory().getId() : null,
                transaction.getSubcategory() != null ? transaction.getSubcategory().getName() : null,
                transaction.getFinancialAccount() != null ? transaction.getFinancialAccount().getId() : null,
                transaction.getFinancialAccount() != null ? transaction.getFinancialAccount().getName() : null,
                transaction.getPaymentMethod(),
                transaction.getStatus(),
                transaction.getCreatedAt(),
                transaction.getUpdatedAt()
        );
    }
}
