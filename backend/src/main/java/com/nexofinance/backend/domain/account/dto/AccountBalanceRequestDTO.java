package com.nexofinance.backend.domain.account.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** Ajustar saldo (#126): quanto há na conta hoje. Pode ser negativo (cheque especial). */
public record AccountBalanceRequestDTO(
        @NotNull(message = "Informe o saldo de hoje")
        @Digits(integer = 13, fraction = 2, message = "O saldo deve ter no máximo 2 casas decimais")
        BigDecimal currentBalance
) {
}
