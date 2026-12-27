package com.nexofinance.backend.domain.transaction.dto;

import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.transaction.RecurringTransaction;
import com.nexofinance.backend.domain.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RecurringTransactionResponseDTO(
        Long id,
        TransactionType type,
        String description,
        BigDecimal amount,
        Long categoryId,
        String categoryName,
        Long subcategoryId,
        String subcategoryName,
        Long financialAccountId,
        String financialAccountName,
        PaymentMethod paymentMethod,
        Integer dayOfMonth,
        String startMonth,
        String endMonth,
        /** Próxima data em que o lançamento acontece; nulo quando a repetição já terminou. */
        LocalDate nextDate,
        /** Conta no mês anterior ao da data (#168). */
        boolean countsForPreviousMonth,
        /** Cada mês vira um gasto planejado no cartão (#187). */
        boolean planned
) {
    public static RecurringTransactionResponseDTO from(RecurringTransaction r, LocalDate nextDate) {
        return new RecurringTransactionResponseDTO(
                r.getId(),
                r.getType(),
                r.getDescription(),
                r.getAmount(),
                r.getCategory().getId(),
                r.getCategory().getName(),
                r.getSubcategory() != null ? r.getSubcategory().getId() : null,
                r.getSubcategory() != null ? r.getSubcategory().getName() : null,
                r.getFinancialAccount() != null ? r.getFinancialAccount().getId() : null,
                r.getFinancialAccount() != null ? r.getFinancialAccount().getName() : null,
                r.getPaymentMethod(),
                r.getDayOfMonth(),
                r.getStartMonth(),
                r.getEndMonth(),
                nextDate,
                r.isCountsForPreviousMonth(),
                r.isPlanned()
        );
    }
}
