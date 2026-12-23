package com.nexofinance.backend.domain.card.dto;

import com.nexofinance.backend.domain.card.InvoicePayment;

import java.math.BigDecimal;
import java.time.LocalDate;

public record InvoicePaymentDTO(Long id, BigDecimal amount, LocalDate paymentDate, Long sourceAccountId, String sourceAccountName) {
    public static InvoicePaymentDTO from(InvoicePayment payment) {
        var source = payment.getSourceAccount();
        return new InvoicePaymentDTO(payment.getId(), payment.getAmount(), payment.getPaymentDate(),
                source != null ? source.getId() : null, source != null ? source.getName() : null);
    }
}
