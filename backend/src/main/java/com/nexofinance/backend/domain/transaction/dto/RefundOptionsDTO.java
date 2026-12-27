package com.nexofinance.backend.domain.transaction.dto;

import java.math.BigDecimal;

/**
 * Quanto ainda dá para estornar em cada alcance (#183). Na compra à vista, os três valores são iguais.
 * As contagens dizem quantas parcelas ainda têm algo a estornar.
 */
public record RefundOptionsDTO(
        BigDecimal installment,
        BigDecimal remaining,
        int remainingCount,
        BigDecimal purchase,
        int purchaseCount
) {
}
