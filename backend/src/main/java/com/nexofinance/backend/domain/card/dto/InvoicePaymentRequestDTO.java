package com.nexofinance.backend.domain.card.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record InvoicePaymentRequestDTO(
        @NotNull(message = "Informe o valor do pagamento")
        @DecimalMin(value = "0.01", message = "O valor do pagamento deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "O valor deve ter no máximo 2 casas decimais")
        BigDecimal amount,

        @NotNull(message = "Informe a data do pagamento")
        LocalDate paymentDate,

        /** Conta de onde saiu o dinheiro (#126), opcional. O valor sai do saldo dela. */
        Long sourceAccountId
) {
    public InvoicePaymentRequestDTO(BigDecimal amount, LocalDate paymentDate) {
        this(amount, paymentDate, null);
    }
}
