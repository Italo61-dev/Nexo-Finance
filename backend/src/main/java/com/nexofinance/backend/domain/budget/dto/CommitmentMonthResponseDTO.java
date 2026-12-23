package com.nexofinance.backend.domain.budget.dto;

import java.math.BigDecimal;
import java.util.List;

/** O que já está comprometido num mês futuro de planejamento (Issue #86). */
public record CommitmentMonthResponseDTO(
        String planningMonth,
        BigDecimal totalAmount,
        /** Parcelas de compras parceladas que caem neste mês. */
        long installmentCount,
        /** Lançamentos (sem contar estornos) que caem neste mês. */
        long itemCount,
        List<CategoryCommitment> categories
) {
    public record CategoryCommitment(Long categoryId, String categoryName, BigDecimal amount) {
    }
}
