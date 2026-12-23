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
        LocalDateTime updatedAt,
        /** Saldo de hoje (#126); nulo no cartão de crédito, que mostra limite. */
        java.math.BigDecimal balance
) {
    public FinancialAccountResponseDTO(Long id, Long userId, String name, String institution, AccountType type,
                                       boolean active, LocalDateTime createdAt, LocalDateTime updatedAt) {
        this(id, userId, name, institution, type, active, createdAt, updatedAt, null);
    }

    public static FinancialAccountResponseDTO fromEntity(FinancialAccount account) {
        return fromEntity(account, null);
    }

    /** {@code movement}: receitas pagas − despesas pagas − faturas pagas com a conta. */
    public static FinancialAccountResponseDTO fromEntity(FinancialAccount account, java.math.BigDecimal movement) {
        java.math.BigDecimal balance = account.getType() == AccountType.CREDIT_CARD ? null
                : account.getInitialBalance().add(movement == null ? java.math.BigDecimal.ZERO : movement);
        return new FinancialAccountResponseDTO(
                account.getId(),
                account.getUser().getId(),
                account.getName(),
                account.getInstitution(),
                account.getType(),
                Boolean.TRUE.equals(account.getActive()),
                account.getCreatedAt(),
                account.getUpdatedAt(),
                balance
        );
    }
}
