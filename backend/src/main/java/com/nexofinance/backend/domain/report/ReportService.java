package com.nexofinance.backend.domain.report;

import com.nexofinance.backend.domain.card.InvoiceService;
import com.nexofinance.backend.domain.report.dto.ReportOverviewDTO;
import com.nexofinance.backend.domain.report.dto.ReportOverviewDTO.CategorySpend;
import com.nexofinance.backend.domain.report.dto.ReportOverviewDTO.MonthTotals;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Gráficos da tela inicial (#128): gastos do mês por categoria e entradas/saídas dos últimos meses. */
@Service
@RequiredArgsConstructor
public class ReportService {

    public static final int MAX_MONTHS = 12;

    private final NamedParameterJdbcTemplate jdbc;
    private final InvoiceService invoiceService;

    @Transactional(readOnly = true)
    public ReportOverviewDTO overview(Long userId, String month, int months) {
        if (months < 1 || months > MAX_MONTHS) {
            throw new IllegalArgumentException("Escolha de 1 a " + MAX_MONTHS + " meses.");
        }
        YearMonth last = month == null || month.isBlank() ? YearMonth.from(invoiceService.billingToday()) : parse(month);
        YearMonth first = last.minusMonths(months - 1L);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("month", last.toString())
                .addValue("first", first.toString())
                .addValue("last", last.toString());

        List<CategorySpend> categories = jdbc.query("""
                SELECT c.id AS category_id, c.name AS category_name,
                       SUM(CASE WHEN t.is_refund THEN -t.amount ELSE t.amount END) AS amount
                FROM transactions t
                JOIN categories c ON c.id = t.category_id
                WHERE t.user_id = :userId AND t.planning_month = :month
                  AND t.type = 'EXPENSE' AND t.transaction_status <> 'CANCELED' AND NOT t.is_planned
                GROUP BY c.id, c.name
                HAVING SUM(CASE WHEN t.is_refund THEN -t.amount ELSE t.amount END) > 0
                ORDER BY amount DESC, c.name ASC
                """, params, (rs, i) -> new CategorySpend(rs.getLong("category_id"), rs.getString("category_name"), rs.getBigDecimal("amount")));

        Map<String, BigDecimal[]> totals = new HashMap<>();
        jdbc.query("""
                SELECT t.planning_month AS month,
                       COALESCE(SUM(CASE WHEN t.type = 'INCOME' THEN t.amount ELSE 0 END), 0) AS income,
                       COALESCE(SUM(CASE WHEN t.type = 'EXPENSE' THEN (CASE WHEN t.is_refund THEN -t.amount ELSE t.amount END) ELSE 0 END), 0) AS expense
                FROM transactions t
                WHERE t.user_id = :userId AND t.planning_month BETWEEN :first AND :last
                  AND t.transaction_status <> 'CANCELED' AND NOT t.is_planned
                GROUP BY t.planning_month
                """, params, rs -> {
            totals.put(rs.getString("month"), new BigDecimal[]{rs.getBigDecimal("income"), rs.getBigDecimal("expense")});
        });

        List<MonthTotals> series = new ArrayList<>();
        for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) {
            BigDecimal[] row = totals.getOrDefault(m.toString(), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            series.add(new MonthTotals(m.toString(), scale(row[0]), scale(row[1])));
        }
        BigDecimal totalExpense = series.get(series.size() - 1).expense();
        return new ReportOverviewDTO(last.toString(), totalExpense,
                categories.stream().map(c -> new CategorySpend(c.categoryId(), c.categoryName(), scale(c.amount()))).toList(),
                series);
    }

    private static BigDecimal scale(BigDecimal value) {
        return value.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private static YearMonth parse(String month) {
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Mês inválido. Use o formato AAAA-MM.");
        }
    }
}
