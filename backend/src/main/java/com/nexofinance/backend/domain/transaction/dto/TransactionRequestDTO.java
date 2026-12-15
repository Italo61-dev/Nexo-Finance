package com.nexofinance.backend.domain.transaction.dto;

import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.transaction.TransactionStatus;
import com.nexofinance.backend.domain.transaction.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TransactionRequestDTO(
        @NotNull(message = "O tipo do lançamento é obrigatório")
        TransactionType type,

        @NotBlank(message = "A descrição do lançamento é obrigatória")
        @Size(max = 255, message = "A descrição deve ter no máximo 255 caracteres")
        String description,

        @NotNull(message = "O valor do lançamento é obrigatório")
        @DecimalMin(value = "0.01", message = "O valor do lançamento deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "O valor deve ter no máximo 13 dígitos inteiros e 2 casas decimais")
        BigDecimal amount,

        @NotNull(message = "A data de referência é obrigatória")
        LocalDate referenceDate,

        LocalDate paymentDate,

        @NotNull(message = "A categoria é obrigatória")
        Long categoryId,

        Long subcategoryId,

        Long financialAccountId,

        PaymentMethod paymentMethod,

        TransactionStatus status
) {
}
