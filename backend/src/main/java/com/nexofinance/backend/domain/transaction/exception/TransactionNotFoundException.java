package com.nexofinance.backend.domain.transaction.exception;

public class TransactionNotFoundException extends RuntimeException {

    public TransactionNotFoundException(Long id) {
        super(String.format("Lançamento financeiro não encontrado para o ID: %d", id));
    }

    protected TransactionNotFoundException(String message) {
        super(message);
    }
}
