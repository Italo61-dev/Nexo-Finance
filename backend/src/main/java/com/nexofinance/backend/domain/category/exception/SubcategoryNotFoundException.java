package com.nexofinance.backend.domain.category.exception;

public class SubcategoryNotFoundException extends RuntimeException {

    public SubcategoryNotFoundException(Long id) {
        super(String.format("Subcategoria não encontrada para o ID: %d", id));
    }
}
