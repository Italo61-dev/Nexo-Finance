package com.nexofinance.backend.domain.transaction;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;

class RecurringTransactionTest {

    private static RecurringTransaction repeating(int day, String start, String end) {
        return RecurringTransaction.builder().dayOfMonth(day).startMonth(start).endMonth(end).build();
    }

    @Test
    @DisplayName("Dia 31 cai no último dia em meses mais curtos, inclusive fevereiro bissexto")
    void day31FallsOnLastDay() {
        RecurringTransaction r = repeating(31, "2027-01", null);
        assertThat(r.dateIn(YearMonth.of(2027, 1))).isEqualTo(LocalDate.of(2027, 1, 31));
        assertThat(r.dateIn(YearMonth.of(2027, 2))).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(r.dateIn(YearMonth.of(2028, 2))).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(r.dateIn(YearMonth.of(2027, 4))).isEqualTo(LocalDate.of(2027, 4, 30));
    }

    @Test
    @DisplayName("Próxima data: ainda neste mês, no mês seguinte, no início futuro, ou nenhuma depois do fim")
    void nextDate() {
        LocalDate today = LocalDate.of(2026, 12, 22);
        assertThat(RecurringTransactionService.nextDate(repeating(28, "2026-12", null), today)).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(RecurringTransactionService.nextDate(repeating(22, "2026-12", null), today)).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(RecurringTransactionService.nextDate(repeating(5, "2026-12", null), today)).isEqualTo(LocalDate.of(2027, 1, 5));
        assertThat(RecurringTransactionService.nextDate(repeating(5, "2027-03", null), today)).isEqualTo(LocalDate.of(2027, 3, 5));
        assertThat(RecurringTransactionService.nextDate(repeating(5, "2026-12", "2026-12"), today)).isNull();
    }
}
