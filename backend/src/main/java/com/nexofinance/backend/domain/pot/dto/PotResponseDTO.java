package com.nexofinance.backend.domain.pot.dto;

import com.nexofinance.backend.domain.pot.AccountPot;

import java.math.BigDecimal;

public record PotResponseDTO(Long id, String name, BigDecimal balance) {

    public static PotResponseDTO from(AccountPot pot) {
        return new PotResponseDTO(pot.getId(), pot.getName(), pot.getBalance());
    }
}
