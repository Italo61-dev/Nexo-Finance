package com.nexofinance.backend.domain.account.dto;

import com.nexofinance.backend.domain.account.AccountType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record FinancialAccountRequestDTO(
        @NotBlank(message = "O nome da conta é obrigatório")
        @Size(max = 100, message = "O nome da conta deve ter no máximo 100 caracteres")
        String name,

        @Size(max = 100, message = "A instituição deve ter no máximo 100 caracteres")
        String institution,

        @NotNull(message = "O tipo da conta é obrigatório")
        AccountType type,

        /** Saldo de hoje, opcional ao criar (#126). Não vale para cartão de crédito. */
        @jakarta.validation.constraints.Digits(integer = 13, fraction = 2, message = "O saldo deve ter no máximo 2 casas decimais")
        java.math.BigDecimal currentBalance
) {
    public FinancialAccountRequestDTO(String name, String institution, AccountType type) {
        this(name, institution, type, null);
    }
}
