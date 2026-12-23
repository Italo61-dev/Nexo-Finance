package com.nexofinance.backend.domain.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Troca de senha (#136). {@code currentPassword} é obrigatória para quem já tem senha;
 * quem só entrou com o Google pode criar uma sem ela. Mesmas regras de senha do cadastro.
 */
public record ChangePasswordRequestDTO(
        @Size(max = 100)
        String currentPassword,

        @NotBlank(message = "A nova senha é obrigatória")
        @Size(min = 8, max = 100, message = "A senha deve ter entre 8 e 100 caracteres")
        @Pattern(
                regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^a-zA-Z0-9]).{8,}$",
                message = "A senha deve conter no mínimo 8 caracteres, incluindo letras maiúsculas, minúsculas, números e caracteres especiais"
        )
        String newPassword
) {
}
