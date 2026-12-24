package com.nexofinance.backend.domain.category.dto;

import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryType;

import java.time.LocalDateTime;

public record CategoryResponseDTO(
        Long id,
        Long userId,
        String name,
        CategoryType type,
        boolean global,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        /** Posição escolhida na lista (#160); nulo quando não foi reordenada. */
        Integer sortPosition
) {
    public static CategoryResponseDTO fromEntity(Category category) {
        return new CategoryResponseDTO(
                category.getId(),
                category.getUser() != null ? category.getUser().getId() : null,
                category.getName(),
                category.getType(),
                category.isGlobal(),
                Boolean.TRUE.equals(category.getActive()),
                category.getCreatedAt(),
                category.getUpdatedAt(),
                category.getSortPosition()
        );
    }
}
