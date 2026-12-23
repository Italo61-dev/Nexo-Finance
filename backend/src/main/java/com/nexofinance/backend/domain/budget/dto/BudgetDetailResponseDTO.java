package com.nexofinance.backend.domain.budget.dto;

import com.nexofinance.backend.domain.budget.AlertStatus;
import com.nexofinance.backend.domain.budget.CategoryAlert;
import com.nexofinance.backend.domain.budget.CategoryBudget;

import java.math.BigDecimal;

public record BudgetDetailResponseDTO(
        BudgetResponseDTO budget,
        BigDecimal spentAmount,
        BigDecimal remainingAmount,
        BigDecimal reachedPercentage,
        AlertStatus alertStatus,
        AlertResponseDTO alert
) {
    public static BudgetDetailResponseDTO of(
            CategoryBudget budget,
            BigDecimal effectiveAlertPercentage,
            CategoryAlert alert
    ) {
        BudgetResponseDTO budgetDTO = BudgetResponseDTO.fromEntity(budget, effectiveAlertPercentage);
        BigDecimal spent = alert != null && alert.getSpentAmount() != null
                ? alert.getSpentAmount()
                : BigDecimal.ZERO.setScale(2);
        BigDecimal remaining = budget.getLimitAmount().subtract(spent);
        BigDecimal reached = alert != null && alert.getReachedPercentage() != null
                ? alert.getReachedPercentage()
                : BigDecimal.ZERO.setScale(2);
        AlertStatus status = alert != null && alert.getAlertStatus() != null
                ? alert.getAlertStatus()
                : AlertStatus.NORMAL;
        AlertResponseDTO alertDTO = alert != null ? AlertResponseDTO.fromEntity(alert) : null;

        return new BudgetDetailResponseDTO(
                budgetDTO,
                spent,
                remaining,
                reached,
                status,
                alertDTO
        );
    }
}
