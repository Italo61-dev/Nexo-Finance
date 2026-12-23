package com.nexofinance.backend.domain.onboarding.dto;

import com.nexofinance.backend.domain.account.dto.FinancialAccountResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetResponseDTO;

import java.math.BigDecimal;
import java.util.List;

/**
 * Consolidated view of the initial configuration (RF20).
 * estimatedFreeBalance = totalIncome - totalFixedExpenses (RN01: fixed expenses are planning-only).
 */
public record OnboardingSummaryResponseDTO(
        Long userId,
        boolean onboardingCompleted,
        String planningMonth,
        BigDecimal monthlyIncome,
        BigDecimal extraIncome,
        BigDecimal totalIncome,
        BigDecimal defaultAlertPercentage,
        List<FixedExpenseResponseDTO> fixedExpenses,
        BigDecimal totalFixedExpenses,
        BigDecimal estimatedFreeBalance,
        List<BudgetResponseDTO> limits,
        BigDecimal totalLimits,
        List<FinancialAccountResponseDTO> accounts
) {
}
