package com.nexofinance.backend.domain.category.exception;

public class CategoriaNotFoundException extends RuntimeException {

    public CategoriaNotFoundException(Long id) {
        super(String.format("Categoria não encontrada para o ID: %d", id));
    }
}
