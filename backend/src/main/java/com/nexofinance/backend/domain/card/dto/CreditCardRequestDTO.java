package com.nexofinance.backend.domain.card.dto;

import com.nexofinance.backend.domain.card.CardBank;
import com.nexofinance.backend.domain.card.CardColor;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreditCardRequestDTO(
        @NotBlank(message = "O apelido do cartão é obrigatório")
        @Size(max = 100, message = "O apelido deve ter no máximo 100 caracteres")
        String name,

        @NotNull(message = "O banco do cartão é obrigatório")
        CardBank bank,

        @Size(max = 100, message = "O nome do banco deve ter no máximo 100 caracteres")
        String otherBankName,

        CardColor color,

        @NotBlank(message = "Os 4 últimos números do cartão são obrigatórios")
        @Pattern(regexp = "\\d{4}", message = "Informe exatamente os 4 últimos números do cartão")
        String lastFourDigits,

        @NotNull(message = "O limite do cartão é obrigatório")
        @DecimalMin(value = "0.01", message = "O limite deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "O limite deve ter no máximo 2 casas decimais")
        BigDecimal creditLimit,

        @NotNull(message = "O dia de vencimento é obrigatório")
        @Min(value = 1, message = "O dia de vencimento deve estar entre 1 e 31")
        @Max(value = 31, message = "O dia de vencimento deve estar entre 1 e 31")
        Integer dueDay,

        @NotNull(message = "Informe quantos dias antes do vencimento a fatura fecha")
        @Min(value = 1, message = "O fechamento deve ser de 1 a 25 dias antes do vencimento")
        @Max(value = 25, message = "O fechamento deve ser de 1 a 25 dias antes do vencimento")
        Integer closingDaysBeforeDue
) {
}
