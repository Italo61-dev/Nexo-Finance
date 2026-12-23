package com.nexofinance.backend.domain.onboarding;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FixedExpenseRepository extends JpaRepository<FixedExpense, Long> {

    @Query("""
            SELECT expense FROM FixedExpense expense
            WHERE expense.user.id = :userId AND expense.active = true
            ORDER BY expense.description ASC, expense.id ASC
            """)
    List<FixedExpense> findActiveByUserIdOrderByDescription(@Param("userId") Long userId);
}
