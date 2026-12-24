package com.nexofinance.backend.domain.category.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** Nova ordem de uma lista (#160): o primeiro id fica em cima. */
public record OrderRequestDTO(
        @NotEmpty(message = "Informe os itens na nova ordem.")
        List<@NotNull Long> ids
) {
}
