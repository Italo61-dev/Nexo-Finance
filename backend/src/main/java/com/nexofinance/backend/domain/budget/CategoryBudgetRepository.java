package com.nexofinance.backend.domain.budget;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface CategoryBudgetRepository extends JpaRepository<CategoryBudget, Long> {

    @Query("""
            SELECT b FROM CategoryBudget b
            JOIN FETCH b.category c
            WHERE b.user.id = :userId
              AND b.referenceMonth = :referenceMonth
            ORDER BY c.name ASC
            """)
    List<CategoryBudget> findByUserIdAndReferenceMonthOrderByCategoryName(
            @Param("userId") Long userId,
            @Param("referenceMonth") String referenceMonth
    );

    @Query("""
            SELECT b FROM CategoryBudget b
            JOIN FETCH b.category c
            WHERE b.id = :id
              AND b.user.id = :userId
            """)
    Optional<CategoryBudget> findByIdAndUserIdWithCategory(
            @Param("id") Long id,
            @Param("userId") Long userId
    );

    /**
     * Locks only the user's CATEGORY_BUDGETS row (without joining CATEGORIES)
     * to serialize concurrent updates/recalculations without contending on shared global categories.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT b FROM CategoryBudget b
            WHERE b.id = :id
              AND b.user.id = :userId
            """)
    Optional<CategoryBudget> findByIdAndUserIdForUpdate(
            @Param("id") Long id,
            @Param("userId") Long userId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT b FROM CategoryBudget b
            WHERE b.user.id = :userId
              AND b.category.id = :categoryId
              AND b.referenceMonth = :referenceMonth
            """)
    Optional<CategoryBudget> findByUserIdAndCategoryIdAndReferenceMonthForUpdate(
            @Param("userId") Long userId,
            @Param("categoryId") Long categoryId,
            @Param("referenceMonth") String referenceMonth
    );

    boolean existsByUser_IdAndCategory_IdAndReferenceMonth(
            Long userId,
            Long categoryId,
            String referenceMonth
    );

    @Query(value = """
            SELECT fp.default_alert_percentage
            FROM financial_profiles fp
            WHERE fp.user_id = :userId
            """, nativeQuery = true)
    Optional<BigDecimal> findDefaultAlertPercentageByUserId(@Param("userId") Long userId);

    @Query(value = """
            SELECT GREATEST(COALESCE(SUM(CASE WHEN t.refund_of_id IS NULL THEN t.amount ELSE -t.amount END), 0), 0)
            FROM transactions t
            WHERE t.user_id = :userId
              AND t.category_id = :categoryId
              AND t.planning_month = :planningMonth
              AND t.type = 'EXPENSE'
              AND t.transaction_status <> 'CANCELED'
            """, nativeQuery = true)
    BigDecimal sumExpenseAmountByUserAndCategoryAndPlanningMonth(
            @Param("userId") Long userId,
            @Param("categoryId") Long categoryId,
            @Param("planningMonth") String planningMonth
    );

    @Query(value = """
            SELECT COALESCE(SUM(CASE WHEN t.refund_of_id IS NULL THEN t.amount ELSE -t.amount END), 0)
            FROM transactions t
            WHERE t.user_id = :userId
              AND t.planning_month = :planningMonth
              AND t.type = :transactionType
              AND t.transaction_status <> 'CANCELED'
            """, nativeQuery = true)
    BigDecimal sumTransactionAmountByUserAndPlanningMonthAndType(
            @Param("userId") Long userId,
            @Param("planningMonth") String planningMonth,
            @Param("transactionType") String transactionType
    );

    // ===== Meses preparados (Issue #110) =====

    /** Marca o mês como preparado. Devolve 1 só para quem marcou primeiro; quem chega depois espera e recebe 0. */
    @Modifying
    @Query(value = """
            INSERT INTO budget_months (user_id, reference_month, created_at)
            VALUES (:userId, :referenceMonth, CURRENT_TIMESTAMP)
            ON CONFLICT (user_id, reference_month) DO NOTHING
            """, nativeQuery = true)
    int markMonthPrepared(@Param("userId") Long userId, @Param("referenceMonth") String referenceMonth);

    @Query(value = """
            SELECT MAX(reference_month) FROM budget_months
            WHERE user_id = :userId AND reference_month < :referenceMonth
            """, nativeQuery = true)
    String findLatestPreparedMonthBefore(@Param("userId") Long userId, @Param("referenceMonth") String referenceMonth);

    @Query(value = """
            SELECT reference_month FROM budget_months
            WHERE user_id = :userId AND reference_month > :referenceMonth
            ORDER BY reference_month
            """, nativeQuery = true)
    List<String> findPreparedMonthsAfter(@Param("userId") Long userId, @Param("referenceMonth") String referenceMonth);

    @Query("""
            SELECT b FROM CategoryBudget b
            JOIN FETCH b.category c
            WHERE b.user.id = :userId
              AND c.id = :categoryId
              AND b.referenceMonth > :referenceMonth
            ORDER BY b.referenceMonth
            """)
    List<CategoryBudget> findByUserIdAndCategoryIdAfterMonth(
            @Param("userId") Long userId,
            @Param("categoryId") Long categoryId,
            @Param("referenceMonth") String referenceMonth
    );
}
