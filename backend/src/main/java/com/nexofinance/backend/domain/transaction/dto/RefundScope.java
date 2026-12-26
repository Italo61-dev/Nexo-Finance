package com.nexofinance.backend.domain.transaction.dto;

/** Alcance do estorno de uma compra parcelada (#183). Na compra à vista, vale sempre só a compra. */
public enum RefundScope {
    /** Só a parcela escolhida; aceita valor parcial. */
    INSTALLMENT,
    /** A parcela escolhida e as seguintes, pelo que falta estornar de cada uma. */
    REMAINING,
    /** Todas as parcelas da compra, pelo que falta estornar de cada uma. */
    PURCHASE
}
