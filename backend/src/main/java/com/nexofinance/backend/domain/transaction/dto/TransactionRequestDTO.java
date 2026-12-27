package com.nexofinance.backend.domain.transaction.dto;

import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.transaction.TransactionStatus;
import com.nexofinance.backend.domain.transaction.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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

        TransactionStatus status,

        @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "O mês de planejamento deve estar no formato YYYY-MM")
        String planningMonth,

        /** Número de parcelas da compra no cartão (#112); vazio ou 1 = à vista. Na compra parcelada, amount é o total. */
        @jakarta.validation.constraints.Min(value = 1, message = "O número de parcelas deve ser de 1 a 24")
        @jakarta.validation.constraints.Max(value = 24, message = "O número de parcelas deve ser de 1 a 24")
        Integer installments,

        /** Estorno avulso no cartão (#116): desconta da fatura e libera o teto da categoria. */
        Boolean refund,

        /** Gasto planejado no cartão (#187): conta no teto, fora da fatura e do limite. Nulo na edição = mantém. */
        Boolean planned
) {
    public TransactionRequestDTO(
            TransactionType type,
            String description,
            BigDecimal amount,
            LocalDate referenceDate,
            LocalDate paymentDate,
            Long categoryId,
            Long subcategoryId,
            Long financialAccountId,
            PaymentMethod paymentMethod,
            TransactionStatus status,
            String planningMonth,
            Integer installments,
            Boolean refund
    ) {
        this(type, description, amount, referenceDate, paymentDate, categoryId, subcategoryId,
                financialAccountId, paymentMethod, status, planningMonth, installments, refund, null);
    }

    public TransactionRequestDTO(
            TransactionType type,
            String description,
            BigDecimal amount,
            LocalDate referenceDate,
            LocalDate paymentDate,
            Long categoryId,
            Long subcategoryId,
            Long financialAccountId,
            PaymentMethod paymentMethod,
            TransactionStatus status,
            String planningMonth,
            Integer installments
    ) {
        this(type, description, amount, referenceDate, paymentDate, categoryId, subcategoryId,
                financialAccountId, paymentMethod, status, planningMonth, installments, null);
    }

    public TransactionRequestDTO(
            TransactionType type,
            String description,
            BigDecimal amount,
            LocalDate referenceDate,
            LocalDate paymentDate,
            Long categoryId,
            Long subcategoryId,
            Long financialAccountId,
            PaymentMethod paymentMethod,
            TransactionStatus status,
            String planningMonth
    ) {
        this(type, description, amount, referenceDate, paymentDate, categoryId, subcategoryId,
                financialAccountId, paymentMethod, status, planningMonth, null);
    }

    public TransactionRequestDTO(
            TransactionType type,
            String description,
            BigDecimal amount,
            LocalDate referenceDate,
            LocalDate paymentDate,
            Long categoryId,
            Long subcategoryId,
            Long financialAccountId,
            PaymentMethod paymentMethod,
            TransactionStatus status
    ) {
        this(type, description, amount, referenceDate, paymentDate, categoryId, subcategoryId,
                financialAccountId, paymentMethod, status, null, null);
    }
}
