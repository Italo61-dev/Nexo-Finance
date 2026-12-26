package com.nexofinance.backend.domain.transaction.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Estorno de uma compra no cartão (#106): valor total ou parcial e a data do estorno.
 * Na compra parcelada (#183), o alcance diz se vale só a parcela, ela e as próximas ou a compra inteira;
 * fora da parcela única, o valor é o que falta estornar de cada parcela e pode ficar vazio.
 */
public record RefundRequestDTO(
        @DecimalMin(value = "0.01", message = "O valor do estorno deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "O valor deve ter no máximo 2 casas decimais")
        BigDecimal amount,

        @NotNull(message = "Informe a data do estorno")
        LocalDate refundDate,

        RefundScope scope
) {
    public RefundRequestDTO(BigDecimal amount, LocalDate refundDate) {
        this(amount, refundDate, null);
    }
}
