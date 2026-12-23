package com.nexofinance.backend.domain.alert.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/** Avisos a marcar como lidos (#129). */
public record DueAlertReadRequestDTO(
        @NotEmpty(message = "Informe os avisos.") @Size(max = 100) List<@Valid Item> items
) {
    public record Item(
            @NotNull @Pattern(regexp = "INVOICE|BILL", message = "Tipo de aviso inválido.") String kind,
            @NotNull Long referenceId,
            @NotNull LocalDate dueDate
    ) {
    }
}
