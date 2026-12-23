package com.nexofinance.backend.domain.card.dto;

import com.nexofinance.backend.domain.transaction.dto.TransactionResponseDTO;

import java.util.List;

public record InvoiceDetailResponseDTO(
        InvoiceResponseDTO invoice,
        List<TransactionResponseDTO> purchases,
        List<InvoicePaymentDTO> payments
) {
}
