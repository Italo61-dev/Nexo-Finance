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
    @Query(value = "SELECT EXISTS (SELECT 1 FROM transactions t WHERE t.financial_account_id = :accountId)", nativeQuery = true)
    boolean isReferencedByTransactions(@Param("accountId") Long accountId);
}
