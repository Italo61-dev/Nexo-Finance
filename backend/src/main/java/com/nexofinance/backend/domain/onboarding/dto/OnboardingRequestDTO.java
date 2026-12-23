package com.nexofinance.backend.domain.onboarding.dto;

import com.nexofinance.backend.domain.account.dto.FinancialAccountRequestDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record OnboardingRequestDTO(
        @NotNull(message = "A renda mensal principal é obrigatória")
        @DecimalMin(value = "0.00", message = "A renda mensal principal não pode ser negativa")
        @Digits(integer = 13, fraction = 2, message = "A renda mensal principal deve ter no máximo 13 dígitos inteiros e 2 casas decimais")
        BigDecimal monthlyIncome,

        Boolean hasExtraIncome,

        @DecimalMin(value = "0.00", message = "A renda extra não pode ser negativa")
        @Digits(integer = 13, fraction = 2, message = "A renda extra deve ter no máximo 13 dígitos inteiros e 2 casas decimais")
        BigDecimal extraIncome,

        @DecimalMin(value = "0.01", message = "O percentual de alerta padrão deve ser maior que zero")
        @DecimalMax(value = "100.00", message = "O percentual de alerta padrão deve ser no máximo 100")
        @Digits(integer = 3, fraction = 2, message = "O percentual de alerta padrão deve ter no máximo 3 dígitos inteiros e 2 casas decimais")
        BigDecimal defaultAlertPercentage,

        @Size(max = 50, message = "São permitidos no máximo 50 gastos fixos")
        List<@NotNull(message = "Gasto fixo não pode ser nulo") @Valid FixedExpenseRequestDTO> fixedExpenses,

        @Size(max = 50, message = "São permitidos no máximo 50 tetos de categoria")
        List<@NotNull(message = "Teto de categoria não pode ser nulo") @Valid OnboardingLimitRequestDTO> limits,

        @Size(max = 20, message = "São permitidas no máximo 20 contas financeiras")
        List<@NotNull(message = "Conta financeira não pode ser nula") @Valid FinancialAccountRequestDTO> accounts
) {
    public List<FixedExpenseRequestDTO> fixedExpensesOrEmpty() {
        return fixedExpenses == null ? List.of() : fixedExpenses;
    }

    public List<OnboardingLimitRequestDTO> limitsOrEmpty() {
        return limits == null ? List.of() : limits;
    }

    public List<FinancialAccountRequestDTO> accountsOrEmpty() {
        return accounts == null ? List.of() : accounts;
    }
}
