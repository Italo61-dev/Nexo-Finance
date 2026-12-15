package com.nexofinance.backend.domain.budget.dto;

import com.nexofinance.backend.domain.budget.CategoryBudget;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record BudgetResponseDTO(
        Long id,
        Long userId,
        Long categoryId,
        String categoryName,
        String referenceMonth,
        BigDecimal limitAmount,
        BigDecimal alertPercentage,
        boolean inheritedAlertPercentage,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static BudgetResponseDTO fromEntity(CategoryBudget budget, BigDecimal effectiveAlertPercentage) {
        return new BudgetResponseDTO(
                budget.getId(),
                budget.getUser().getId(),
                budget.getCategory().getId(),
                budget.getCategory().getName(),
                budget.getReferenceMonth(),
                budget.getLimitAmount(),
                effectiveAlertPercentage,
                budget.getAlertPercentage() == null,
                budget.getCreatedAt(),
                budget.getUpdatedAt()
        );
    }
}
