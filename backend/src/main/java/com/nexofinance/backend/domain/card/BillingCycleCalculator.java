package com.nexofinance.backend.domain.card;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Computes credit card billing cycles from the due day and how many days before it the invoice closes (#86 decisions 1-5).
 */
@Component
@RequiredArgsConstructor
public class BillingCycleCalculator {

    public static final int MIN_DUE_DAY = 1;
    public static final int MAX_DUE_DAY = 31;
    public static final int MIN_CLOSING_DAYS = 1;
    public static final int MAX_CLOSING_DAYS = 25;

    private final BusinessDayCalendar calendar;

    /**
     * Due date in the given month: a day missing in the month falls back to its last day,
     * and a non-business day moves to the next business day.
     */
    public LocalDate dueDate(YearMonth month, int dueDay) {
        validate(dueDay, MIN_CLOSING_DAYS);
        LocalDate nominal = month.atDay(Math.min(dueDay, month.lengthOfMonth()));
        return calendar.nextBusinessDay(nominal);
    }

    /** Closing date for the invoice due in the given month, keeping the configured lead time after the due date shift. */
    public LocalDate closingDate(YearMonth dueMonth, int dueDay, int closingDaysBefore) {
        validate(dueDay, closingDaysBefore);
        return dueDate(dueMonth, dueDay).minusDays(closingDaysBefore);
    }

    /** The cycle a purchase made on {@code purchaseDate} belongs to. */
    public BillingCycle cycleFor(LocalDate purchaseDate, int dueDay, int closingDaysBefore) {
        return cycles(purchaseDate, dueDay, closingDaysBefore, 1).get(0);
    }

    /**
     * {@code count} consecutive cycles, starting with the one still open on {@code referenceDate}
     * (the first whose closing date is after the reference date).
     */
    public List<BillingCycle> cycles(LocalDate referenceDate, int dueDay, int closingDaysBefore, int count) {
        validate(dueDay, closingDaysBefore);
        if (count < 1 || count > 24) {
            throw new IllegalArgumentException("A quantidade de faturas deve estar entre 1 e 24.");
        }

        YearMonth dueMonth = YearMonth.from(referenceDate).minusMonths(1);
        while (!closingDate(dueMonth, dueDay, closingDaysBefore).isAfter(referenceDate)) {
            dueMonth = dueMonth.plusMonths(1);
        }

        List<BillingCycle> cycles = new ArrayList<>(count);
        LocalDate previousClosing = closingDate(dueMonth.minusMonths(1), dueDay, closingDaysBefore);
        for (int i = 0; i < count; i++, dueMonth = dueMonth.plusMonths(1)) {
            LocalDate due = dueDate(dueMonth, dueDay);
            LocalDate closing = due.minusDays(closingDaysBefore);
            cycles.add(new BillingCycle(previousClosing, closing.minusDays(1), closing, due, YearMonth.from(closing)));
            previousClosing = closing;
        }
        return cycles;
    }

    private void validate(int dueDay, int closingDaysBefore) {
        if (dueDay < MIN_DUE_DAY || dueDay > MAX_DUE_DAY) {
            throw new IllegalArgumentException("O dia de vencimento deve estar entre 1 e 31.");
        }
        if (closingDaysBefore < MIN_CLOSING_DAYS || closingDaysBefore > MAX_CLOSING_DAYS) {
            throw new IllegalArgumentException("O fechamento deve ser de 1 a 25 dias antes do vencimento.");
        }
    }
}
