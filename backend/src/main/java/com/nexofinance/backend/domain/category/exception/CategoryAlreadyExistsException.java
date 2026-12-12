package com.nexofinance.backend.domain.category.exception;

public class CategoryAlreadyExistsException extends RuntimeException {

    public CategoryAlreadyExistsException(String name, String type) {
        super(String.format("Já existe uma categoria cadastrada com o nome '%s' e tipo '%s'", name, type));
    }
}
