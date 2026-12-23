package com.nexofinance.backend.domain.auth.dto;

/**
 * Client ID público do Google para o botão "Entrar com o Google" (#139).
 * Vazio quando o login com Google não está configurado.
 */
public record GoogleConfigDTO(String clientId) {
}
