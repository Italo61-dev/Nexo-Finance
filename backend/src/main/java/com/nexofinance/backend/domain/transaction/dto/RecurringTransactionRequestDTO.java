package com.nexofinance.backend.domain.transaction.dto;

import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.transaction.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Lançamento que se repete todo mês (#125). */
public record RecurringTransactionRequestDTO(
        @NotNull(message = "O tipo do lançamento é obrigatório")
        TransactionType type,

        @NotBlank(message = "A descrição é obrigatória")
        @Size(max = 255, message = "A descrição deve ter no máximo 255 caracteres")
        String description,

        @NotNull(message = "Informe o valor")
        @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "O valor deve ter no máximo 2 casas decimais")
        BigDecimal amount,

        @NotNull(message = "A categoria é obrigatória")
        Long categoryId,

        Long subcategoryId,

        Long financialAccountId,

        PaymentMethod paymentMethod,

        @NotNull(message = "Informe o dia do mês")
        @Min(value = 1, message = "O dia deve ser de 1 a 31")
        @Max(value = 31, message = "O dia deve ser de 1 a 31")
        Integer dayOfMonth,

        /** Primeiro mês (AAAA-MM); vazio = mês atual. */
        @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])", message = "O mês deve estar no formato AAAA-MM")
        String startMonth,

        /** Último mês (AAAA-MM); vazio = sem fim. */
        @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])", message = "O mês deve estar no formato AAAA-MM")
        String endMonth,

        /** Conta no mês anterior ao da data (#168, #178); não vale no cartão, que segue a fatura. */
        Boolean countsForPreviousMonth,

        /** Cada mês vira um gasto planejado (#187); só no cartão. */
        Boolean planned
) {
    public RecurringTransactionRequestDTO(TransactionType type, String description, BigDecimal amount, Long categoryId,
                                          Long subcategoryId, Long financialAccountId, PaymentMethod paymentMethod,
                                          Integer dayOfMonth, String startMonth, String endMonth, Boolean countsForPreviousMonth) {
        this(type, description, amount, categoryId, subcategoryId, financialAccountId, paymentMethod, dayOfMonth,
                startMonth, endMonth, countsForPreviousMonth, null);
    }
}
