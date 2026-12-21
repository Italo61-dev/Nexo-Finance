package com.nexofinance.backend.domain.card;

/** Invoice states (#86, decision 8). A partially paid invoice stays CLOSED until fully paid. */
public enum InvoiceStatus {
    OPEN,
    CLOSED,
    PAID
}
