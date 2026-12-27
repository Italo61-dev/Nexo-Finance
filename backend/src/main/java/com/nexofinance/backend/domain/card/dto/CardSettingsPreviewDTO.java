package com.nexofinance.backend.domain.card.dto;

import java.util.List;

/**
 * Faturas de um cartão já salvo com uma configuração ainda não salva (#184).
 *
 * @param currentKept a fatura aberta tem movimento e continua com as datas atuais: a nova configuração só vale
 *                    a partir da seguinte
 * @param cycles      a fatura aberta e as próximas, como vão ficar depois de salvar
 */
public record CardSettingsPreviewDTO(boolean currentKept, List<BillingCycleDTO> cycles) {
}
