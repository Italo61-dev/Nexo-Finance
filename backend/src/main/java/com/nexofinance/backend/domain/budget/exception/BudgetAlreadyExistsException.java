package com.nexofinance.backend.domain.budget.exception;

public class BudgetAlreadyExistsException extends RuntimeException {

    public BudgetAlreadyExistsException(String categoryName, String referenceMonth) {
        super(String.format(
                "Já existe um orçamento cadastrado para a categoria '%s' no mês '%s'",
                categoryName,
                referenceMonth
        ));
    }
}
