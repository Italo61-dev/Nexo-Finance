package com.nexofinance.backend.domain.onboarding.dto;

import com.nexofinance.backend.domain.onboarding.FixedExpense;

import java.math.BigDecimal;

public record FixedExpenseResponseDTO(
        Long id,
        String description,
        BigDecimal amount
) {
    public static FixedExpenseResponseDTO fromEntity(FixedExpense expense) {
        return new FixedExpenseResponseDTO(expense.getId(), expense.getDescription(), expense.getAmount());
    }
}
