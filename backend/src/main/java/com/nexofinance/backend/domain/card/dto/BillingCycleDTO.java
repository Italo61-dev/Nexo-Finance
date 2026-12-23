package com.nexofinance.backend.domain.card.dto;

import com.nexofinance.backend.domain.card.BillingCycle;

import java.time.LocalDate;

public record BillingCycleDTO(
        LocalDate purchasesFrom,
        LocalDate purchasesUntil,
        LocalDate closingDate,
        LocalDate dueDate,
        String planningMonth
) {
    public static BillingCycleDTO from(BillingCycle cycle) {
        return new BillingCycleDTO(
                cycle.purchasesFrom(),
                cycle.purchasesUntil(),
                cycle.closingDate(),
                cycle.dueDate(),
                cycle.planningMonth().toString()
        );
    }
}
