package com.nexofinance.backend.domain.card;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * One credit card billing cycle.
 *
 * @param purchasesFrom  first purchase date that belongs to this invoice (previous closing date, inclusive)
 * @param purchasesUntil last purchase date that belongs to this invoice (day before closing, inclusive)
 * @param closingDate    invoice closing date; purchases on this day go to the next invoice
 * @param dueDate        invoice due date, already shifted to a business day
 * @param planningMonth  budget planning month consumed by purchases of this invoice (month of the closing date)
 */
public record BillingCycle(
        LocalDate purchasesFrom,
        LocalDate purchasesUntil,
        LocalDate closingDate,
        LocalDate dueDate,
        YearMonth planningMonth
) {
    public boolean contains(LocalDate purchaseDate) {
        return !purchaseDate.isBefore(purchasesFrom) && !purchaseDate.isAfter(purchasesUntil);
    }
}
