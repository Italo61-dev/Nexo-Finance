package com.nexofinance.backend.domain.category.exception;

/**
 * Thrown when a permanent deletion is requested for a category or subcategory
 * that is already referenced by financial history (transactions, budgets or alerts).
 */
public class CategoryInUseException extends RuntimeException {

    public CategoryInUseException(String message) {
        super(message);
    }
}
