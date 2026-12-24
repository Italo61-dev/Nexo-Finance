package com.nexofinance.backend.domain.account.dto;

import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccount;
import com.nexofinance.backend.domain.pot.dto.PotResponseDTO;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.LocalDateTime;
import java.util.List;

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
        java.math.BigDecimal balance,
        /** Cofrinhos da conta (#177); o saldo acima já inclui o que está neles. */
        List<PotResponseDTO> pots
) {
    public FinancialAccountResponseDTO(Long id, Long userId, String name, String institution, AccountType type,
                                       boolean active, LocalDateTime createdAt, LocalDateTime updatedAt) {
        this(id, userId, name, institution, type, active, createdAt, updatedAt, null, List.of());
    }

    /** Saldo fora dos cofrinhos; nulo no cartão de crédito. Não vai na resposta: a tela calcula pelos cofrinhos. */
    @JsonIgnore
    public java.math.BigDecimal availableBalance() {
        return balance == null ? null
                : balance.subtract(pots.stream().map(PotResponseDTO::balance).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
    }

    public static FinancialAccountResponseDTO fromEntity(FinancialAccount account) {
        return fromEntity(account, null, List.of());
    }

    /** {@code movement}: receitas pagas − despesas pagas − faturas pagas com a conta. */
    public static FinancialAccountResponseDTO fromEntity(FinancialAccount account, java.math.BigDecimal movement, List<PotResponseDTO> pots) {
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
                balance,
                pots
        );
    }
}
