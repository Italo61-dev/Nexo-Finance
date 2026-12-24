package com.nexofinance.backend.domain.transaction.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.List;

/** Nova ordem dos lançamentos de um dia (#160): o primeiro id fica em cima. */
public record DayOrderRequestDTO(
        @NotNull(message = "Informe o dia.")
        LocalDate referenceDate,
        @NotEmpty(message = "Informe os lançamentos do dia.")
        List<@NotNull Long> transactionIds
) {
}
