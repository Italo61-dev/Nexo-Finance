package com.nexofinance.backend.domain.account;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FinancialAccountRepository extends JpaRepository<FinancialAccount, Long> {

    @Query("SELECT account FROM FinancialAccount account WHERE account.user.id = :userId AND account.active = true ORDER BY account.name ASC")
    List<FinancialAccount> findActiveByUserIdOrderByName(@Param("userId") Long userId);

    @Query("SELECT account FROM FinancialAccount account WHERE account.user.id = :userId ORDER BY account.name ASC")
    List<FinancialAccount> findAllByUserIdOrderByName(@Param("userId") Long userId);

    @Query("""
            SELECT CASE WHEN COUNT(account) > 0 THEN true ELSE false END
            FROM FinancialAccount account
            WHERE account.user.id = :userId AND LOWER(TRIM(account.name)) = LOWER(TRIM(:name))
            """)
    boolean existsByUserIdAndNameIgnoreCase(@Param("userId") Long userId, @Param("name") String name);

    @Query("""
            SELECT CASE WHEN COUNT(account) > 0 THEN true ELSE false END
            FROM FinancialAccount account
            WHERE account.user.id = :userId
              AND LOWER(TRIM(account.name)) = LOWER(TRIM(:name))
              AND account.id <> :id
            """)
    boolean existsByUserIdAndNameIgnoreCaseAndIdNot(
            @Param("userId") Long userId,
            @Param("name") String name,
            @Param("id") Long id
    );

    Optional<FinancialAccount> findByIdAndUser_Id(Long id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT account FROM FinancialAccount account WHERE account.id = :id AND account.user.id = :userId")
    Optional<FinancialAccount> findByIdAndUserIdForUpdate(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * True when at least one transaction points to the account.
     */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM transactions t WHERE t.financial_account_id = :accountId)
                OR EXISTS (SELECT 1 FROM invoice_payments p WHERE p.source_account_id = :accountId)
                OR EXISTS (SELECT 1 FROM account_transfers x WHERE x.from_account_id = :accountId OR x.to_account_id = :accountId)
            """, nativeQuery = true)
    boolean isReferencedByTransactions(@Param("accountId") Long accountId);

    /** Movimento de cada conta (#126): receitas pagas − despesas pagas − faturas pagas com ela ± transferências (#127). */
    interface MovementRow {
        Long getAccountId();
        java.math.BigDecimal getMovement();
    }

    @Query(value = """
            SELECT a.id AS accountId,
                   COALESCE((SELECT SUM(CASE WHEN t.type = 'INCOME' THEN t.amount ELSE -t.amount END)
                             FROM transactions t
                             WHERE t.financial_account_id = a.id AND t.user_id = :userId
                               AND t.transaction_status = 'PAID'), 0)
                 - COALESCE((SELECT SUM(p.amount) FROM invoice_payments p
                             WHERE p.source_account_id = a.id AND p.user_id = :userId), 0)
                 + COALESCE((SELECT SUM(x.amount) FROM account_transfers x
                             WHERE x.to_account_id = a.id AND x.user_id = :userId), 0)
                 - COALESCE((SELECT SUM(x.amount) FROM account_transfers x
                             WHERE x.from_account_id = a.id AND x.user_id = :userId), 0) AS movement
            FROM financial_accounts a
            WHERE a.user_id = :userId AND a.account_type <> 'CREDIT_CARD'
            """, nativeQuery = true)
    List<MovementRow> findMovements(@Param("userId") Long userId);

    /** Limite usado de cada cartão (#126): compras não canceladas (estornos descontam) − pagamentos de fatura. */
    interface UsedLimitRow {
        Long getAccountId();
        java.math.BigDecimal getUsed();
    }

    @Query(value = """
            SELECT a.id AS accountId,
                   COALESCE((SELECT SUM(CASE WHEN t.is_refund THEN -t.amount ELSE t.amount END)
                             FROM transactions t
                             WHERE t.financial_account_id = a.id AND t.user_id = :userId
                               AND t.type = 'EXPENSE' AND t.transaction_status <> 'CANCELED'
                               AND NOT t.is_planned), 0)
                 - COALESCE((SELECT SUM(p.amount) FROM invoice_payments p
                             JOIN card_invoices i ON i.id = p.invoice_id
                             JOIN credit_cards c ON c.id = i.credit_card_id
                             WHERE c.financial_account_id = a.id AND p.user_id = :userId), 0) AS used
            FROM financial_accounts a
            WHERE a.user_id = :userId AND a.account_type = 'CREDIT_CARD'
            """, nativeQuery = true)
    List<UsedLimitRow> findUsedLimits(@Param("userId") Long userId);
}
