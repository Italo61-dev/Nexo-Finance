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
        AlertResponseDTO alert,
        /** Parte de {@code spentAmount} que ainda é gasto planejado no cartão (#187). */
        BigDecimal plannedAmount
) {
    public BudgetDetailResponseDTO(BudgetResponseDTO budget, BigDecimal spentAmount, BigDecimal remainingAmount,
                                   BigDecimal reachedPercentage, AlertStatus alertStatus, AlertResponseDTO alert) {
        this(budget, spentAmount, remainingAmount, reachedPercentage, alertStatus, alert, BigDecimal.ZERO.setScale(2));
    }

    public static BudgetDetailResponseDTO of(
            CategoryBudget budget,
            BigDecimal effectiveAlertPercentage,
            CategoryAlert alert
    ) {
        return of(budget, effectiveAlertPercentage, alert, null);
    }

    public static BudgetDetailResponseDTO of(
            CategoryBudget budget,
            BigDecimal effectiveAlertPercentage,
            CategoryAlert alert,
            BigDecimal plannedAmount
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
                alertDTO,
                (plannedAmount != null ? plannedAmount : BigDecimal.ZERO).setScale(2, java.math.RoundingMode.HALF_UP)
        );
    }
}
