package com.nexofinance.backend.domain.budget.dto;

import java.math.BigDecimal;
import java.util.List;

public record MonthlyPlanningSummaryResponseDTO(
        String planningMonth,
        BigDecimal totalIncome,
        BigDecimal totalExpenses,
        BigDecimal globalBalance,
        BigDecimal totalBudgetLimit,
        BigDecimal totalBudgetCommitted,
        BigDecimal totalBudgetRemaining,
        int activeAlertCount,
        int unreadAlertCount,
        List<BudgetDetailResponseDTO> categories
) {
}
