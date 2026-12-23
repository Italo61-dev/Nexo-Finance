package com.nexofinance.backend.domain.category.exception;

public class SubcategoryAlreadyExistsException extends RuntimeException {

    public SubcategoryAlreadyExistsException(String name) {
        super(String.format("Já existe uma subcategoria com o nome '%s' nesta categoria (inclusive entre as arquivadas)", name));
    }
}
