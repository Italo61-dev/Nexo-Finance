package com.nexofinance.backend.domain.transaction.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Estorno de uma compra no cartão (#106): valor total ou parcial e a data do estorno. */
public record RefundRequestDTO(
        @NotNull(message = "Informe o valor do estorno")
        @DecimalMin(value = "0.01", message = "O valor do estorno deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "O valor deve ter no máximo 2 casas decimais")
        BigDecimal amount,

        @NotNull(message = "Informe a data do estorno")
        LocalDate refundDate
) {
}
