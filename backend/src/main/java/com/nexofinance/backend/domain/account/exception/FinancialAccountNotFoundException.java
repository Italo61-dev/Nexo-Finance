package com.nexofinance.backend.domain.account.exception;

public class FinancialAccountNotFoundException extends RuntimeException {

    public FinancialAccountNotFoundException(Long id) {
        super(String.format("Conta financeira não encontrada para o ID: %d", id));
    }
}
