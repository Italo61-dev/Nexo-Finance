package com.nexofinance.backend.domain.category.exception;

public class CategoryAlreadyExistsException extends RuntimeException {

    public CategoryAlreadyExistsException(String name, String type) {
        super(String.format("Já existe uma categoria de %s chamada '%s' (inclusive entre as arquivadas)", typeLabel(type), name));
    }

    private static String typeLabel(String type) {
        if ("INCOME".equals(type)) {
            return "receita";
        }
        if ("EXPENSE".equals(type)) {
            return "despesa";
        }
        return type;
    }
}
