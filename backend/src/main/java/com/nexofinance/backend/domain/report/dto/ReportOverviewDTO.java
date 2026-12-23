package com.nexofinance.backend.domain.report.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Dados dos gráficos (#128). Mesma base dos Lançamentos e dos Tetos: mês de planejamento,
 * sem cancelados, estornos descontando das despesas.
 */
public record ReportOverviewDTO(
        String month,
        BigDecimal totalExpense,
        List<CategorySpend> categories,
        List<MonthTotals> months
) {
    public record CategorySpend(Long categoryId, String categoryName, BigDecimal amount) {
    }

    public record MonthTotals(String month, BigDecimal income, BigDecimal expense) {
    }
}
