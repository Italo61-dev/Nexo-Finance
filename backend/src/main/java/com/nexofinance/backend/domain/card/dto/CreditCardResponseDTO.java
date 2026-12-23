package com.nexofinance.backend.domain.card.dto;

import com.nexofinance.backend.domain.card.CardBank;
import com.nexofinance.backend.domain.card.CardColor;
import com.nexofinance.backend.domain.card.CreditCard;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Card data plus the invoice still open today. The id of the card is the id of its financial account. */
public record CreditCardResponseDTO(
        Long accountId,
        String name,
        CardBank bank,
        String bankName,
        CardColor color,
        String lastFourDigits,
        BigDecimal creditLimit,
        int dueDay,
        int closingDaysBeforeDue,
        boolean active,
        BillingCycleDTO openCycle,
        InvoiceResponseDTO nextInvoice,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        /** Limite usado (#126): compras não canceladas, inclusive parcelas futuras, menos estornos e pagamentos. */
        BigDecimal usedLimit,
        /** Limite − usado; negativo quando passou do limite. */
        BigDecimal availableLimit
) {
    public static CreditCardResponseDTO from(CreditCard card, BillingCycleDTO openCycle, InvoiceResponseDTO nextInvoice) {
        return from(card, openCycle, nextInvoice, BigDecimal.ZERO);
    }

    public static CreditCardResponseDTO from(CreditCard card, BillingCycleDTO openCycle, InvoiceResponseDTO nextInvoice, BigDecimal used) {
        BigDecimal usedLimit = used == null || used.signum() < 0 ? BigDecimal.ZERO : used;
        return new CreditCardResponseDTO(
                card.getAccount().getId(),
                card.getAccount().getName(),
                card.getBank(),
                card.getAccount().getInstitution(),
                card.getColor(),
                card.getLastFourDigits(),
                card.getCreditLimit(),
                card.getDueDay(),
                card.getClosingDaysBeforeDue(),
                Boolean.TRUE.equals(card.getAccount().getActive()),
                openCycle,
                nextInvoice,
                card.getCreatedAt(),
                card.getUpdatedAt(),
                usedLimit,
                card.getCreditLimit().subtract(usedLimit)
        );
    }
}
