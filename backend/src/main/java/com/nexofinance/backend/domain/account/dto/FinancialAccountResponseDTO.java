package com.nexofinance.backend.domain.account.dto;

import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccount;

import java.time.LocalDateTime;

public record FinancialAccountResponseDTO(
        Long id,
        Long userId,
        String name,
        String institution,
        AccountType type,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static FinancialAccountResponseDTO fromEntity(FinancialAccount account) {
        return new FinancialAccountResponseDTO(
                account.getId(),
                account.getUser().getId(),
                account.getName(),
                account.getInstitution(),
                account.getType(),
                Boolean.TRUE.equals(account.getActive()),
                account.getCreatedAt(),
                account.getUpdatedAt()
        );
    }
}
