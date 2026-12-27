package com.nexofinance.backend.domain.card.dto;

import com.nexofinance.backend.domain.transaction.dto.TransactionResponseDTO;

import java.util.List;

public record InvoiceDetailResponseDTO(
        InvoiceResponseDTO invoice,
        List<TransactionResponseDTO> purchases,
        List<InvoicePaymentDTO> payments,
        /** Gastos planejados com data nesta fatura (#187): aparecem à parte, fora do total a pagar. */
        List<TransactionResponseDTO> planned
) {
}
