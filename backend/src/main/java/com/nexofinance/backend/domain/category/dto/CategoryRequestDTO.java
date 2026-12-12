package com.nexofinance.backend.domain.category.dto;

import com.nexofinance.backend.domain.category.CategoryType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CategoryRequestDTO(
        @NotBlank(message = "O nome da categoria é obrigatório")
        @Size(max = 100, message = "O nome da categoria deve ter no máximo 100 caracteres")
        String name,

        @NotNull(message = "O tipo da categoria é obrigatório (INCOME ou EXPENSE)")
        CategoryType type
) {
}
