package com.nexofinance.backend.domain.pot;

import com.nexofinance.backend.domain.transaction.exception.TransactionNotFoundException;

/** Reaproveita o tratamento 404 dos lançamentos. */
public class PotNotFoundException extends TransactionNotFoundException {

    public PotNotFoundException(Long id) {
        super(String.format("Cofrinho não encontrado para o ID: %d", id));
    }
}
