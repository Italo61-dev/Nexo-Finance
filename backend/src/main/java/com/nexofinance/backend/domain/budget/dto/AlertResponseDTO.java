package com.nexofinance.backend.domain.budget.dto;

import com.nexofinance.backend.domain.budget.AlertStatus;
import com.nexofinance.backend.domain.budget.CategoryAlert;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AlertResponseDTO(
        Long id,
        Long userId,
        Long categoryId,
        String categoryName,
        String referenceMonth,
        AlertStatus alertStatus,
        BigDecimal spentAmount,
        BigDecimal reachedPercentage,
        LocalDateTime notifiedAt,
        boolean read,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static AlertResponseDTO fromEntity(CategoryAlert alert) {
        return new AlertResponseDTO(
                alert.getId(),
                alert.getUser().getId(),
                alert.getCategory().getId(),
                alert.getCategory().getName(),
                alert.getReferenceMonth(),
                alert.getAlertStatus(),
                alert.getSpentAmount(),
                alert.getReachedPercentage(),
                alert.getNotifiedAt(),
                Boolean.TRUE.equals(alert.getRead()),
                alert.getCreatedAt(),
                alert.getUpdatedAt()
        );
    }
}
