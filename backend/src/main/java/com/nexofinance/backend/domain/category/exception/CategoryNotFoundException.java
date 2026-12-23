package com.nexofinance.backend.domain.category.exception;

public class CategoryNotFoundException extends RuntimeException {

    public CategoryNotFoundException(Long id) {
        super(String.format("Categoria não encontrada para o ID: %d", id));
    }
}
