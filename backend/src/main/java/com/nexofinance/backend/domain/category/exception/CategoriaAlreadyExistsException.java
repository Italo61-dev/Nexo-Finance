package com.nexofinance.backend.domain.category.exception;

public class CategoriaAlreadyExistsException extends RuntimeException {

    public CategoriaAlreadyExistsException(String nome, String tipo) {
        super(String.format("Já existe uma categoria cadastrada com o nome '%s' e tipo '%s'", nome, tipo));
    }
}
