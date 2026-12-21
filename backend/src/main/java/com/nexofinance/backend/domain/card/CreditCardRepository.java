package com.nexofinance.backend.domain.card;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CreditCardRepository extends JpaRepository<CreditCard, Long> {

    @Query("""
            SELECT card FROM CreditCard card JOIN FETCH card.account account
            WHERE account.user.id = :userId AND (:includeArchived = true OR account.active = true)
            ORDER BY account.name ASC
            """)
    List<CreditCard> findByUserId(@Param("userId") Long userId, @Param("includeArchived") boolean includeArchived);

    @Query("SELECT card FROM CreditCard card JOIN FETCH card.account account WHERE account.id = :accountId AND account.user.id = :userId")
    Optional<CreditCard> findByAccountIdAndUserId(@Param("accountId") Long accountId, @Param("userId") Long userId);

    boolean existsByAccount_Id(Long accountId);

    /** Serializes invoice creation for one card (Issue #105). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT card FROM CreditCard card WHERE card.id = :id")
    Optional<CreditCard> lockById(@Param("id") Long id);
}
