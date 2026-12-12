package com.nexofinance.backend.domain.category.exception;

public class SubcategoriaAlreadyExistsException extends RuntimeException {

    public SubcategoriaAlreadyExistsException(String nome) {
        super(String.format("Já existe uma subcategoria com o nome '%s' nesta categoria", nome));
    }
}
