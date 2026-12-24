package com.nexofinance.backend.domain.pot.dto;

import com.nexofinance.backend.domain.pot.PotMovementType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PotMovementRequestDTO(
        @NotNull(message = "Escolha guardar ou resgatar")
        PotMovementType type,

        @NotNull(message = "Informe o valor")
        @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "O valor deve ter no máximo 2 casas decimais")
        BigDecimal amount,

        @NotNull(message = "Informe a data")
        LocalDate date
) {
}
