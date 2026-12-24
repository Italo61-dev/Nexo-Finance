package com.nexofinance.backend.domain.transaction;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RecurringTransactionRepository extends JpaRepository<RecurringTransaction, Long> {

    @EntityGraph(attributePaths = {"category", "subcategory", "financialAccount"})
    List<RecurringTransaction> findByUserIdAndActiveTrueOrderByDayOfMonthAscDescriptionAsc(Long userId);

    @EntityGraph(attributePaths = {"category", "subcategory", "financialAccount", "user"})
    Optional<RecurringTransaction> findByIdAndUserId(Long id, Long userId);

    /**
     * Repetições ativas que ainda têm meses a criar até {@code horizon}; as que contam para o mês anterior
     * vão até {@code previousMonthHorizon} (#168).
     */
    @Query("""
            SELECT r.id FROM RecurringTransaction r
            WHERE r.user.id = :userId AND r.active = true
              AND r.startMonth <= (CASE WHEN r.countsForPreviousMonth = true THEN :previousMonthHorizon ELSE :horizon END)
              AND (r.generatedUntil IS NULL
                   OR r.generatedUntil < (CASE WHEN r.countsForPreviousMonth = true THEN :previousMonthHorizon ELSE :horizon END))
              AND (r.endMonth IS NULL OR r.generatedUntil IS NULL OR r.generatedUntil < r.endMonth)
            """)
    List<Long> findDueIds(@Param("userId") Long userId, @Param("horizon") String horizon,
                          @Param("previousMonthHorizon") String previousMonthHorizon);

    /** Trava a repetição para que dois pedidos ao mesmo tempo não criem o mesmo mês. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RecurringTransaction r JOIN FETCH r.user WHERE r.id = :id")
    Optional<RecurringTransaction> findForUpdate(@Param("id") Long id);
}
