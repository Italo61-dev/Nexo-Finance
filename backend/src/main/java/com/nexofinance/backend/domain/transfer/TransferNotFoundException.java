package com.nexofinance.backend.domain.transfer;

import com.nexofinance.backend.domain.transaction.exception.TransactionNotFoundException;

/** Responde 404 como os lançamentos. */
public class TransferNotFoundException extends TransactionNotFoundException {

    public TransferNotFoundException(Long id) {
        super(String.format("Transferência não encontrada para o ID: %d", id));
    }
}
