package com.nexofinance.backend.domain.account.exception;

/**
 * Thrown when a permanent deletion is requested for an account already referenced by transactions.
 */
public class FinancialAccountInUseException extends RuntimeException {

    public FinancialAccountInUseException(String message) {
        super(message);
    }
}
