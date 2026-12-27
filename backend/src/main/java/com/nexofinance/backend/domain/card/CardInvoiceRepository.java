package com.nexofinance.backend.domain.card;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface CardInvoiceRepository extends JpaRepository<CardInvoice, Long> {

    @Query("SELECT i FROM CardInvoice i WHERE i.card.id = :cardId ORDER BY i.purchasesFrom ASC")
    List<CardInvoice> findByCardIdOrdered(@Param("cardId") Long cardId);

    /** Card purchases of a cycle minus refunds (#106); canceled ones do not count. */
    @Query(value = """
            SELECT COALESCE(SUM(CASE WHEN t.is_refund THEN -t.amount ELSE t.amount END), 0) FROM transactions t
            WHERE t.user_id = :userId AND t.financial_account_id = :accountId
              AND t.type = 'EXPENSE' AND t.transaction_status <> 'CANCELED' AND NOT t.is_planned
              AND t.reference_date >= :fromDate AND t.reference_date < :closingDate
            """, nativeQuery = true)
    BigDecimal sumPurchases(@Param("userId") Long userId, @Param("accountId") Long accountId,
                            @Param("fromDate") LocalDate from, @Param("closingDate") LocalDate closing);

    @Query(value = """
            SELECT COUNT(*) FROM transactions t
            WHERE t.user_id = :userId AND t.financial_account_id = :accountId
              AND t.type = 'EXPENSE' AND t.transaction_status <> 'CANCELED' AND NOT t.is_refund AND NOT t.is_planned
              AND t.reference_date >= :fromDate AND t.reference_date < :closingDate
            """, nativeQuery = true)
    long countPurchases(@Param("userId") Long userId, @Param("accountId") Long accountId,
                        @Param("fromDate") LocalDate from, @Param("closingDate") LocalDate closing);

    /** Data da última compra ou parcela ainda válida no cartão (#157): até onde a lista de faturas precisa ir. */
    @Query(value = """
            SELECT MAX(t.reference_date) FROM transactions t
            WHERE t.user_id = :userId AND t.financial_account_id = :accountId
              AND t.type = 'EXPENSE' AND t.transaction_status <> 'CANCELED' AND NOT t.is_refund AND NOT t.is_planned
            """, nativeQuery = true)
    LocalDate findLastPurchaseDate(@Param("userId") Long userId, @Param("accountId") Long accountId);

    @Query(value = "SELECT MIN(t.reference_date) FROM transactions t WHERE t.user_id = :userId AND t.financial_account_id = :accountId",
            nativeQuery = true)
    LocalDate findFirstPurchaseDate(@Param("userId") Long userId, @Param("accountId") Long accountId);
}
