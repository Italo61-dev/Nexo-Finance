package com.nexofinance.backend.domain.card;

import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Set;

/**
 * Brazilian business-day calendar used to shift credit card due dates (#86, #99).
 * Non-business days: weekends, national holidays (including Good Friday) and Carnival Monday/Tuesday.
 * Corpus Christi stays a business day; municipal holidays are handled by manual date editing.
 */
@Component
public class BusinessDayCalendar {

    private static final Set<MonthDay> FIXED_NATIONAL_HOLIDAYS = Set.of(
            MonthDay.of(1, 1),   // Confraternização Universal
            MonthDay.of(4, 21),  // Tiradentes
            MonthDay.of(5, 1),   // Dia do Trabalho
            MonthDay.of(9, 7),   // Independência
            MonthDay.of(10, 12), // Nossa Senhora Aparecida
            MonthDay.of(11, 2),  // Finados
            MonthDay.of(11, 15), // Proclamação da República
            MonthDay.of(11, 20), // Dia Nacional de Zumbi e da Consciência Negra
            MonthDay.of(12, 25)  // Natal
    );

    public boolean isBusinessDay(LocalDate date) {
        DayOfWeek dayOfWeek = date.getDayOfWeek();
        if (dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY) {
            return false;
        }
        if (FIXED_NATIONAL_HOLIDAYS.contains(MonthDay.from(date))) {
            return false;
        }
        LocalDate easter = easterSunday(date.getYear());
        return !date.equals(easter.minusDays(2))   // Sexta-feira Santa
                && !date.equals(easter.minusDays(48)) // Segunda de Carnaval
                && !date.equals(easter.minusDays(47)); // Terça de Carnaval
    }

    public LocalDate nextBusinessDay(LocalDate date) {
        LocalDate current = date;
        while (!isBusinessDay(current)) {
            current = current.plusDays(1);
        }
        return current;
    }

    /** Easter Sunday (Gregorian calendar, anonymous algorithm). */
    static LocalDate easterSunday(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(year, month, day);
    }
}
