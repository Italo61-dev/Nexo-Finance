package com.nexofinance.backend.domain.card.dto;

import com.nexofinance.backend.domain.card.InvoicePayment;

import java.math.BigDecimal;
import java.time.LocalDate;

public record InvoicePaymentDTO(Long id, BigDecimal amount, LocalDate paymentDate) {
    public static InvoicePaymentDTO from(InvoicePayment payment) {
        return new InvoicePaymentDTO(payment.getId(), payment.getAmount(), payment.getPaymentDate());
    }
}
