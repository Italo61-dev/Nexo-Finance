package com.nexofinance.backend.domain.pot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PotUpdateRequestDTO(
        @NotBlank(message = "Dê um nome ao cofrinho")
        @Size(max = 60, message = "O nome deve ter no máximo 60 caracteres")
        String name
) {
}
