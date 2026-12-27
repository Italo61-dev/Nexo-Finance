package com.nexofinance.backend.domain.transaction.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.util.List;

/**
 * Estorno registrado: o lançamento de estorno (da parcela aberta, ou o primeiro) e os meses de planejamento
 * em que os estornos entraram (#192), para a tela conferir os alertas do teto de cada um.
 */
public record RefundResultDTO(@JsonUnwrapped TransactionResponseDTO refund, List<String> refundMonths) {
}
