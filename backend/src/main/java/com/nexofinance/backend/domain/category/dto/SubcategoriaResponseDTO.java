package com.nexofinance.backend.domain.category.dto;

import com.nexofinance.backend.domain.category.Subcategoria;

import java.time.LocalDateTime;

public record SubcategoriaResponseDTO(
        Long id,
        Long categoriaId,
        String nome,
        boolean ativo,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static SubcategoriaResponseDTO fromEntity(Subcategoria subcategoria) {
        return new SubcategoriaResponseDTO(
                subcategoria.getId(),
                subcategoria.getCategoria().getId(),
                subcategoria.getNome(),
                Boolean.TRUE.equals(subcategoria.getAtivo()),
                subcategoria.getCreatedAt(),
                subcategoria.getUpdatedAt()
        );
    }
}
