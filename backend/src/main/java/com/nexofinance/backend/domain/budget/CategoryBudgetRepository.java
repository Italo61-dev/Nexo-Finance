package com.nexofinance.backend.domain.budget;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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
            SELECT COALESCE(SUM(t.amount), 0)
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
            SELECT COALESCE(SUM(t.amount), 0)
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
}
