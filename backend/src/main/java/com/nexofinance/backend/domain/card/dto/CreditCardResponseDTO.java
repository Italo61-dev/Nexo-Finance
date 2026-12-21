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
        LocalDateTime updatedAt
) {
    public static CreditCardResponseDTO from(CreditCard card, BillingCycleDTO openCycle, InvoiceResponseDTO nextInvoice) {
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
                card.getUpdatedAt()
        );
    }
}
