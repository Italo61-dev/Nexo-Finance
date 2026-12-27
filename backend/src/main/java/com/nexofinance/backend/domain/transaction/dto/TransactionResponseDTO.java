package com.nexofinance.backend.domain.transaction.dto;

import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.transaction.Transaction;
import com.nexofinance.backend.domain.transaction.TransactionStatus;
import com.nexofinance.backend.domain.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record TransactionResponseDTO(
        Long id,
        Long userId,
        TransactionType type,
        String description,
        BigDecimal amount,
        LocalDate referenceDate,
        String planningMonth,
        LocalDate paymentDate,
        Long categoryId,
        String categoryName,
        Long subcategoryId,
        String subcategoryName,
        Long financialAccountId,
        String financialAccountName,
        PaymentMethod paymentMethod,
        TransactionStatus status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        /** Compra estornada por este lançamento; nulo quando não é estorno ou é estorno avulso (#106/#116). */
        Long refundOfId,
        /** Quanto desta compra já foi estornado (estornos não cancelados). */
        BigDecimal refundedAmount,
        /** Compra parcelada (#112); nulos quando é à vista. */
        Long installmentPurchaseId,
        Integer installmentNumber,
        Integer installmentCount,
        BigDecimal installmentTotalAmount,
        LocalDate installmentPurchaseDate,
        /** Estorno (ligado a uma compra ou avulso). */
        boolean refund,
        /** Repetição que criou este lançamento (#125); nulo quando não se repete. */
        Long recurringTransactionId,
        /** Posição escolhida dentro do dia (#160); nulo quando não foi reordenado. */
        Integer dayPosition,
        /** Gasto planejado no cartão (#187): conta no teto, não na fatura. */
        boolean planned,
        /** Planejado cujo mês acabou sem confirmação: saiu do teto ("Não feito"). */
        boolean planReleased
) {
    public static TransactionResponseDTO fromEntity(Transaction transaction) {
        return fromEntity(transaction, BigDecimal.ZERO);
    }

    public static TransactionResponseDTO fromEntity(Transaction transaction, BigDecimal refundedAmount) {
        return new TransactionResponseDTO(
                transaction.getId(),
                transaction.getUser().getId(),
                transaction.getType(),
                transaction.getDescription(),
                transaction.getAmount(),
                transaction.getReferenceDate(),
                transaction.getPlanningMonth(),
                transaction.getPaymentDate(),
                transaction.getCategory().getId(),
                transaction.getCategory().getName(),
                transaction.getSubcategory() != null ? transaction.getSubcategory().getId() : null,
                transaction.getSubcategory() != null ? transaction.getSubcategory().getName() : null,
                transaction.getFinancialAccount() != null ? transaction.getFinancialAccount().getId() : null,
                transaction.getFinancialAccount() != null ? transaction.getFinancialAccount().getName() : null,
                transaction.getPaymentMethod(),
                transaction.getStatus(),
                transaction.getCreatedAt(),
                transaction.getUpdatedAt(),
                transaction.getRefundOf() != null ? transaction.getRefundOf().getId() : null,
                refundedAmount != null ? refundedAmount : BigDecimal.ZERO,
                transaction.getInstallmentPurchase() != null ? transaction.getInstallmentPurchase().getId() : null,
                transaction.getInstallmentPurchase() != null ? transaction.getInstallmentNumber() : null,
                transaction.getInstallmentPurchase() != null ? transaction.getInstallmentPurchase().getInstallmentCount() : null,
                transaction.getInstallmentPurchase() != null ? transaction.getInstallmentPurchase().getTotalAmount() : null,
                transaction.getInstallmentPurchase() != null ? transaction.getInstallmentPurchase().getPurchaseDate() : null,
                transaction.isRefund(),
                transaction.getRecurringTransaction() != null ? transaction.getRecurringTransaction().getId() : null,
                transaction.getDayPosition(),
                transaction.isPlanned(),
                transaction.isPlanReleased()
        );
    }
}
