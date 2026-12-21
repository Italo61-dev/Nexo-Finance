package com.nexofinance.backend.domain.transaction;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TransactionRepository extends JpaRepository<Transaction, Long>, JpaSpecificationExecutor<Transaction> {

    @Override
    @EntityGraph(attributePaths = {"category", "subcategory", "financialAccount"})
    Page<Transaction> findAll(Specification<Transaction> spec, Pageable pageable);

    @Query("""
            SELECT t FROM Transaction t
            JOIN FETCH t.category c
            LEFT JOIN FETCH t.subcategory s
            LEFT JOIN FETCH t.financialAccount fa
            WHERE t.id = :id
              AND t.user.id = :userId
            """)
    Optional<Transaction> findByIdAndUserIdWithDetails(
            @Param("id") Long id,
            @Param("userId") Long userId
    );

    @Query("""
            SELECT t FROM Transaction t
            JOIN FETCH t.category c
            LEFT JOIN FETCH t.subcategory s
            LEFT JOIN FETCH t.financialAccount fa
            WHERE t.user.id = :userId AND fa.id = :accountId
              AND t.referenceDate >= :fromDate AND t.referenceDate < :untilDate
            ORDER BY t.referenceDate DESC, t.id DESC
            """)
    java.util.List<Transaction> findCardPurchases(
            @Param("userId") Long userId,
            @Param("accountId") Long accountId,
            @Param("fromDate") java.time.LocalDate from,
            @Param("untilDate") java.time.LocalDate until
    );
}
