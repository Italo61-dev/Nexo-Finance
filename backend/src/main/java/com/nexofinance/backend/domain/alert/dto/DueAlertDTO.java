package com.nexofinance.backend.domain.alert.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Aviso de vencimento (#129). {@code kind}: INVOICE (fatura de cartão) ou BILL (conta a pagar).
 * {@code stage}: SOON (vence em até 3 dias) ou OVERDUE (já venceu). {@code daysUntilDue} é negativo quando venceu.
 * Para fatura, {@code accountId} é o cartão e {@code dueMonth} a fatura; para conta, {@code planningMonth} é o mês dela.
 */
public record DueAlertDTO(
        String kind,
        Long referenceId,
        String title,
        BigDecimal amount,
        LocalDate dueDate,
        long daysUntilDue,
        String stage,
        boolean read,
        Long accountId,
        String dueMonth,
        String planningMonth
) {
}
