package com.nexofinance.backend.domain.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** O usuário só muda o próprio nome; o e-mail é o login e fica como está (#136). */
public record UpdateProfileRequestDTO(
        @NotBlank(message = "O nome é obrigatório")
        @Size(min = 2, max = 150, message = "O nome deve ter entre 2 e 150 caracteres")
        String name
) {
}
