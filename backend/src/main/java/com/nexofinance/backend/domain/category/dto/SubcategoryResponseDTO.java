package com.nexofinance.backend.domain.category.dto;

import com.nexofinance.backend.domain.category.Subcategory;

import java.time.LocalDateTime;

public record SubcategoryResponseDTO(
        Long id,
        Long categoryId,
        String name,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static SubcategoryResponseDTO fromEntity(Subcategory subcategory) {
        return new SubcategoryResponseDTO(
                subcategory.getId(),
                subcategory.getCategory().getId(),
                subcategory.getName(),
                Boolean.TRUE.equals(subcategory.getActive()),
                subcategory.getCreatedAt(),
                subcategory.getUpdatedAt()
        );
    }
}
