package com.nexofinance.backend.domain.pot.dto;

import com.nexofinance.backend.domain.pot.PotMovement;
import com.nexofinance.backend.domain.pot.PotMovementType;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PotMovementResponseDTO(Long id, PotMovementType type, BigDecimal amount, LocalDate date) {

    public static PotMovementResponseDTO from(PotMovement movement) {
        return new PotMovementResponseDTO(movement.getId(), movement.getType(), movement.getAmount(), movement.getMovementDate());
    }
}
