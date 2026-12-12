package com.nexofinance.backend.domain.category.dto;

import com.nexofinance.backend.domain.category.CategoriaTipo;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CategoriaRequestDTO(
        @NotBlank(message = "O nome da categoria é obrigatório")
        @Size(max = 100, message = "O nome da categoria deve ter no máximo 100 caracteres")
        String nome,

        @NotNull(message = "O tipo da categoria é obrigatório (RECEITA ou DESPESA)")
        CategoriaTipo tipo
) {
}
