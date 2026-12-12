package com.nexofinance.backend.domain.category.dto;

import com.nexofinance.backend.domain.category.Categoria;
import com.nexofinance.backend.domain.category.CategoriaTipo;

import java.time.LocalDateTime;

public record CategoriaResponseDTO(
        Long id,
        Long usuarioId,
        String nome,
        CategoriaTipo tipo,
        boolean global,
        boolean ativo,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static CategoriaResponseDTO fromEntity(Categoria categoria) {
        return new CategoriaResponseDTO(
                categoria.getId(),
                categoria.getUsuario() != null ? categoria.getUsuario().getId() : null,
                categoria.getNome(),
                categoria.getTipo(),
                categoria.isGlobal(),
                Boolean.TRUE.equals(categoria.getAtivo()),
                categoria.getCreatedAt(),
                categoria.getUpdatedAt()
        );
    }
}
