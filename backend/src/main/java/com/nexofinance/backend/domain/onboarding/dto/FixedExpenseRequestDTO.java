package com.nexofinance.backend.domain.onboarding.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record FixedExpenseRequestDTO(
        @NotBlank(message = "A descrição do gasto fixo é obrigatória")
        @Size(max = 150, message = "A descrição do gasto fixo deve ter no máximo 150 caracteres")
        String description,

        @NotNull(message = "O valor do gasto fixo é obrigatório")
        @DecimalMin(value = "0.01", message = "O valor do gasto fixo deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "O valor do gasto fixo deve ter no máximo 13 dígitos inteiros e 2 casas decimais")
        BigDecimal amount
) {
}
