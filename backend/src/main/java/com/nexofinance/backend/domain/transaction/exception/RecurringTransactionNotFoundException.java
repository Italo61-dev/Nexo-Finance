package com.nexofinance.backend.domain.transaction.exception;

/** Repetição não encontrada ou de outro usuário (#125): responde 404 como um lançamento. */
public class RecurringTransactionNotFoundException extends TransactionNotFoundException {

    public RecurringTransactionNotFoundException(Long id) {
        super(String.format("Repetição não encontrada para o ID: %d", id));
    }
}
