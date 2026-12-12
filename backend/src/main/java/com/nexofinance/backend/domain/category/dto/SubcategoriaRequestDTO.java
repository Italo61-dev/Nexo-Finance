package com.nexofinance.backend.domain.category.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SubcategoriaRequestDTO(
        @NotBlank(message = "O nome da subcategoria é obrigatório")
        @Size(max = 100, message = "O nome da subcategoria deve ter no máximo 100 caracteres")
        String nome
) {
}
