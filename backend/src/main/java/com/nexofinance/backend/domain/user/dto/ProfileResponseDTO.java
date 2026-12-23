package com.nexofinance.backend.domain.user.dto;

import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.User;

import java.time.LocalDateTime;

/** Dados do próprio usuário na tela de perfil (#136). {@code hasPassword}: falso para quem só entrou com o Google. */
public record ProfileResponseDTO(
        Long id,
        String name,
        String email,
        AuthProvider authProvider,
        boolean hasPassword,
        LocalDateTime createdAt
) {
    public static ProfileResponseDTO fromEntity(User user) {
        return new ProfileResponseDTO(user.getId(), user.getName(), user.getEmail(), user.getAuthProvider(),
                user.getPasswordHash() != null, user.getCreatedAt());
    }
}
