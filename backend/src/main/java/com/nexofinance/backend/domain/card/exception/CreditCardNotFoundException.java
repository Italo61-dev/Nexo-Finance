package com.nexofinance.backend.domain.card.exception;

public class CreditCardNotFoundException extends RuntimeException {

    public CreditCardNotFoundException(Long accountId) {
        super(String.format("Cartão de crédito não encontrado para a conta ID %d", accountId));
    }
}
