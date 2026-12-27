package com.nexofinance.backend.domain.transaction.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

/** "Já comprei" (#187): a data e o valor real do gasto planejado. */
public record ConfirmPlannedRequestDTO(
        @NotNull(message = "Informe a data da compra")
        LocalDate referenceDate,

        @NotNull(message = "Informe o valor da compra")
        @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "O valor deve ter no máximo 13 dígitos inteiros e 2 casas decimais")
        BigDecimal amount
) {
}
