package com.nexofinance.backend.domain.budget.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record BudgetUpdateRequestDTO(
        @NotNull(message = "O teto mensal é obrigatório")
        @DecimalMin(value = "0.01", message = "O teto mensal deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "O teto mensal deve ter no máximo 13 dígitos inteiros e 2 casas decimais")
        BigDecimal limitAmount,

        @DecimalMin(value = "0.01", message = "O percentual de alerta deve ser maior que zero")
        @DecimalMax(value = "100.00", message = "O percentual de alerta deve ser no máximo 100")
        @Digits(integer = 3, fraction = 2, message = "O percentual de alerta deve ter no máximo 3 dígitos inteiros e 2 casas decimais")
        BigDecimal alertPercentage
) {
}
