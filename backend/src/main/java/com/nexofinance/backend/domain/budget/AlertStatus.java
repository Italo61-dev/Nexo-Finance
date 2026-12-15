package com.nexofinance.backend.domain.budget;

import java.math.BigDecimal;

public enum AlertStatus {
    NORMAL(0),
    WARNING(1),
    LIMIT_REACHED(2),
    EXCEEDED(3);

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private final int severity;

    AlertStatus(int severity) {
        this.severity = severity;
    }

    public boolean isMoreSevereThan(AlertStatus other) {
        return other != null && this.severity > other.severity;
    }

    /**
     * Classifies budget consumption using exact BigDecimal arithmetic without division rounding drift:
     * - EXCEEDED: spent > limit
     * - LIMIT_REACHED: spent == limit
     * - WARNING: spent < limit and (spent * 100) >= (limit * alertPercentage)
     * - NORMAL: otherwise
     */
    public static AlertStatus classify(BigDecimal spentAmount, BigDecimal limitAmount, BigDecimal alertPercentage) {
        if (spentAmount == null || limitAmount == null || alertPercentage == null) {
            throw new IllegalArgumentException("Valores de consumo, limite e percentual de alerta são obrigatórios");
        }
        if (limitAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("O limite mensal deve ser maior que zero");
        }
        if (spentAmount.compareTo(limitAmount) > 0) {
            return EXCEEDED;
        }
        if (spentAmount.compareTo(limitAmount) == 0) {
            return LIMIT_REACHED;
        }

        BigDecimal scaledSpent = spentAmount.multiply(ONE_HUNDRED);
        BigDecimal threshold = limitAmount.multiply(alertPercentage);
        if (scaledSpent.compareTo(threshold) >= 0) {
            return WARNING;
        }
        return NORMAL;
    }
}
