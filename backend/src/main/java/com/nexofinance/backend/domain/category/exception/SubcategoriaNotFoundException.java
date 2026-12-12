package com.nexofinance.backend.domain.category.exception;

public class SubcategoriaNotFoundException extends RuntimeException {

    public SubcategoriaNotFoundException(Long id) {
        super(String.format("Subcategoria não encontrada para o ID: %d", id));
    }
}
