package com.nexofinance.backend.domain.account.exception;

public class FinancialAccountAlreadyExistsException extends RuntimeException {

    public FinancialAccountAlreadyExistsException(String name) {
        super(String.format("Já existe uma conta chamada '%s' (inclusive entre as arquivadas)", name));
    }
}
