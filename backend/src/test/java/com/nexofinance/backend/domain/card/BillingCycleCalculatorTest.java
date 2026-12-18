package com.nexofinance.backend.domain.card;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BillingCycleCalculatorTest {

    private final BusinessDayCalendar calendar = new BusinessDayCalendar();
    private final BillingCycleCalculator calculator = new BillingCycleCalculator(calendar);

    @Test
    @DisplayName("Exemplo obrigatório da #86: fecha 20/06, vence 01/07")
    void shouldMatchMandatoryExampleFromIssue86() {
        // 01/07/2027 is a Thursday (business day); 11 days before = 20/06
        int dueDay = 1;
        int closingDays = 11;

        BillingCycle june19 = calculator.cycleFor(LocalDate.of(2027, 6, 19), dueDay, closingDays);
        assertThat(june19.closingDate()).isEqualTo(LocalDate.of(2027, 6, 20));
        assertThat(june19.dueDate()).isEqualTo(LocalDate.of(2027, 7, 1));
        assertThat(june19.planningMonth()).isEqualTo(YearMonth.of(2027, 6));

        BillingCycle june21 = calculator.cycleFor(LocalDate.of(2027, 6, 21), dueDay, closingDays);
        assertThat(june21.dueDate().getMonthValue()).isEqualTo(8);
        assertThat(june21.planningMonth()).isEqualTo(YearMonth.of(2027, 7));
    }

    @Test
    @DisplayName("Compra no dia do fechamento vai para a fatura seguinte")
    void purchaseOnClosingDayGoesToNextInvoice() {
        BillingCycle onClosing = calculator.cycleFor(LocalDate.of(2027, 6, 20), 1, 11);
        assertThat(onClosing.closingDate()).isAfter(LocalDate.of(2027, 6, 20));
        assertThat(onClosing.purchasesFrom()).isEqualTo(LocalDate.of(2027, 6, 20));
        assertThat(onClosing.contains(LocalDate.of(2027, 6, 20))).isTrue();
    }

    @Test
    @DisplayName("Vencimento no domingo passa para segunda e o fechamento acompanha")
    void dueDateOnSundayMovesToMondayAndClosingFollows() {
        // 01/08/2027 is a Sunday
        assertThat(LocalDate.of(2027, 8, 1).getDayOfWeek().name()).isEqualTo("SUNDAY");
        LocalDate due = calculator.dueDate(YearMonth.of(2027, 8), 1);
        assertThat(due).isEqualTo(LocalDate.of(2027, 8, 2));
        assertThat(calculator.closingDate(YearMonth.of(2027, 8), 1, 6)).isEqualTo(LocalDate.of(2027, 7, 27));
    }

    @Test
    @DisplayName("Dia 31 em mês de 30 dias vai para o último dia do mês (e depois para dia útil)")
    void missingDayFallsBackToLastDayOfMonth() {
        // 30/06/2027 is a Wednesday
        assertThat(calculator.dueDate(YearMonth.of(2027, 6), 31)).isEqualTo(LocalDate.of(2027, 6, 30));
        // 28/02/2027 is a Sunday -> Monday 01/03
        assertThat(calculator.dueDate(YearMonth.of(2027, 2), 31)).isEqualTo(LocalDate.of(2027, 3, 1));
    }

    @Test
    @DisplayName("Feriados nacionais, Sexta-feira Santa e Carnaval não são dias úteis; Corpus Christi é")
    void holidaysAndCarnival() {
        // Easter 2027: 28/03 -> Good Friday 26/03, Carnival 08/02 and 09/02, Corpus Christi 27/05
        assertThat(BusinessDayCalendar.easterSunday(2027)).isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(calendar.isBusinessDay(LocalDate.of(2027, 3, 26))).isFalse();
        assertThat(calendar.isBusinessDay(LocalDate.of(2027, 2, 8))).isFalse();
        assertThat(calendar.isBusinessDay(LocalDate.of(2027, 2, 9))).isFalse();
        assertThat(calendar.isBusinessDay(LocalDate.of(2027, 2, 10))).isTrue();
        assertThat(calendar.isBusinessDay(LocalDate.of(2027, 5, 27))).isTrue();
        assertThat(calendar.isBusinessDay(LocalDate.of(2027, 11, 15))).isFalse();
        assertThat(calendar.isBusinessDay(LocalDate.of(2026, 11, 20))).isFalse(); // Friday, Consciência Negra

        // Due day 8 in February 2027 falls on Carnival Monday -> moves to Wednesday 10/02
        assertThat(calculator.dueDate(YearMonth.of(2027, 2), 8)).isEqualTo(LocalDate.of(2027, 2, 10));
        // Due day 25 in December 2026 (Christmas, Friday) -> Monday 28/12
        assertThat(calculator.dueDate(YearMonth.of(2026, 12), 25)).isEqualTo(LocalDate.of(2026, 12, 28));
    }

    @Test
    @DisplayName("Cartões com ciclos diferentes levam compras da mesma data a planejamentos diferentes")
    void differentCardsSameDateDifferentPlanning() {
        LocalDate purchase = LocalDate.of(2027, 6, 15);
        BillingCycle closesOn10 = calculator.cycleFor(purchase, 17, 7);  // closes ~10/06 -> already closed -> July
        BillingCycle closesOn25 = calculator.cycleFor(purchase, 5, 10);  // closes ~25/06 -> June
        assertThat(closesOn10.planningMonth()).isEqualTo(YearMonth.of(2027, 7));
        assertThat(closesOn25.planningMonth()).isEqualTo(YearMonth.of(2027, 6));
    }

    @Test
    @DisplayName("Ciclos consecutivos não deixam buracos nem sobreposição")
    void consecutiveCyclesAreContiguous() {
        List<BillingCycle> cycles = calculator.cycles(LocalDate.of(2027, 1, 10), 31, 7, 12);
        assertThat(cycles).hasSize(12);
        assertThat(cycles.get(0).contains(LocalDate.of(2027, 1, 10))).isTrue();
        for (int i = 1; i < cycles.size(); i++) {
            assertThat(cycles.get(i).purchasesFrom()).isEqualTo(cycles.get(i - 1).closingDate());
            assertThat(cycles.get(i).purchasesUntil()).isEqualTo(cycles.get(i).closingDate().minusDays(1));
            assertThat(calendar.isBusinessDay(cycles.get(i).dueDate())).isTrue();
        }
    }

    @Test
    @DisplayName("Recusa configurações fora dos limites")
    void rejectsInvalidSettings() {
        assertThatThrownBy(() -> calculator.cycles(LocalDate.now(), 0, 7, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.cycles(LocalDate.now(), 32, 7, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.cycles(LocalDate.now(), 10, 0, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.cycles(LocalDate.now(), 10, 26, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.cycles(LocalDate.now(), 10, 7, 25)).isInstanceOf(IllegalArgumentException.class);
    }
}
