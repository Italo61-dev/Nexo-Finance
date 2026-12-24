package com.nexofinance.backend.domain.pot.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record PotCreateRequestDTO(
        @NotBlank(message = "Dê um nome ao cofrinho")
        @Size(max = 60, message = "O nome deve ter no máximo 60 caracteres")
        String name,

        /** Quanto já está guardado; vazio = nada. */
        @DecimalMin(value = "0.00", message = "O valor não pode ser negativo")
        @Digits(integer = 13, fraction = 2, message = "O valor deve ter no máximo 2 casas decimais")
        BigDecimal initialAmount,

        /** O valor já faz parte do saldo da conta no app (padrão); falso soma o valor ao saldo da conta. */
        Boolean alreadyInBalance
) {
}
