package com.nexofinance.backend.domain.budget.exception;

public class BudgetNotFoundException extends RuntimeException {

    public BudgetNotFoundException(Long id) {
        super(String.format("Orçamento não encontrado para o ID: %d", id));
    }
}
