package com.nexofinance.backend.domain.budget.exception;

public class AlertNotFoundException extends RuntimeException {

    public AlertNotFoundException(Long id) {
        super(String.format("Alerta de categoria não encontrado para o ID: %d", id));
    }
}
