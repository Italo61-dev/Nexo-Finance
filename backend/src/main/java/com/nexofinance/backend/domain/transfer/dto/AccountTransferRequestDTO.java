package com.nexofinance.backend.domain.transfer.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AccountTransferRequestDTO(
        @NotNull(message = "Escolha a conta de origem")
        Long fromAccountId,

        @NotNull(message = "Escolha a conta de destino")
        Long toAccountId,

        @NotNull(message = "Informe o valor")
        @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "O valor deve ter no máximo 2 casas decimais")
        BigDecimal amount,

        @NotNull(message = "Informe a data")
        LocalDate transferDate,

        @Size(max = 100, message = "A descrição deve ter no máximo 100 caracteres")
        String description
) {
}
