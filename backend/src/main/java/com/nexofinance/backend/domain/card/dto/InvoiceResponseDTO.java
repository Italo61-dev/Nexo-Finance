package com.nexofinance.backend.domain.card.dto;

import com.nexofinance.backend.domain.card.InvoiceStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Card invoice. {@code id} is null for upcoming invoices whose cycle has not started yet (dates are a forecast).
 * {@code current} marks the invoice open today; {@code overdue} a closed invoice past its due date.
 * Pagamento a mais vira crédito (#188): {@code previousCredit} é o crédito das faturas anteriores usado nesta,
 * {@code creditLeft} o que sobra dela para a seguinte. {@code remainingAmount} já desconta o crédito.
 */
public record InvoiceResponseDTO(
        Long id,
        String dueMonth,
        LocalDate purchasesFrom,
        LocalDate purchasesUntil,
        LocalDate closingDate,
        LocalDate dueDate,
        String planningMonth,
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        BigDecimal remainingAmount,
        long purchaseCount,
        InvoiceStatus status,
        boolean current,
        boolean upcoming,
        boolean overdue,
        BigDecimal previousCredit,
        BigDecimal creditLeft
) {
}
