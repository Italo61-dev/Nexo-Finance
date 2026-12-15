package com.nexofinance.backend.domain.budget;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CategoryAlertRepository extends JpaRepository<CategoryAlert, Long> {

    @Query("""
            SELECT a FROM CategoryAlert a
            JOIN FETCH a.category c
            WHERE a.user.id = :userId
              AND a.referenceMonth = :referenceMonth
            ORDER BY c.name ASC
            """)
    List<CategoryAlert> findByUserIdAndReferenceMonthOrderByCategoryName(
            @Param("userId") Long userId,
            @Param("referenceMonth") String referenceMonth
    );

    @Query("""
            SELECT a FROM CategoryAlert a
            JOIN FETCH a.category c
            WHERE a.user.id = :userId
              AND a.referenceMonth = :referenceMonth
              AND (a.alertStatus <> com.nexofinance.backend.domain.budget.AlertStatus.NORMAL OR a.notifiedAt IS NOT NULL)
            ORDER BY c.name ASC
            """)
    List<CategoryAlert> findTriggeredByUserIdAndReferenceMonthOrderByCategoryName(
            @Param("userId") Long userId,
            @Param("referenceMonth") String referenceMonth
    );

    @Query("""
            SELECT a FROM CategoryAlert a
            JOIN FETCH a.category c
            WHERE a.user.id = :userId
            ORDER BY a.referenceMonth DESC, c.name ASC
            """)
    List<CategoryAlert> findAllByUserIdOrderByReferenceMonthDescCategoryNameAsc(@Param("userId") Long userId);

    @Query("""
            SELECT a FROM CategoryAlert a
            JOIN FETCH a.category c
            WHERE a.user.id = :userId
              AND (a.alertStatus <> com.nexofinance.backend.domain.budget.AlertStatus.NORMAL OR a.notifiedAt IS NOT NULL)
            ORDER BY a.referenceMonth DESC, c.name ASC
            """)
    List<CategoryAlert> findTriggeredByUserIdOrderByReferenceMonthDescCategoryNameAsc(@Param("userId") Long userId);

    Optional<CategoryAlert> findByUser_IdAndCategory_IdAndReferenceMonth(
            Long userId,
            Long categoryId,
            String referenceMonth
    );

    @Query("""
            SELECT a FROM CategoryAlert a
            JOIN FETCH a.category c
            WHERE a.id = :id
              AND a.user.id = :userId
            """)
    Optional<CategoryAlert> findByIdAndUserIdWithCategory(
            @Param("id") Long id,
            @Param("userId") Long userId
    );
}
