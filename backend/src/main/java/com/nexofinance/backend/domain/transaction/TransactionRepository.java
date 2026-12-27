package com.nexofinance.backend.domain.transaction;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TransactionRepository extends JpaRepository<Transaction, Long>, JpaSpecificationExecutor<Transaction> {

    @Override
    @EntityGraph(attributePaths = {"category", "subcategory", "financialAccount", "installmentPurchase"})
    Page<Transaction> findAll(Specification<Transaction> spec, Pageable pageable);

    @Query("""
            SELECT t FROM Transaction t
            JOIN FETCH t.category c
            LEFT JOIN FETCH t.subcategory s
            LEFT JOIN FETCH t.financialAccount fa
            LEFT JOIN FETCH t.installmentPurchase ip
            WHERE t.id = :id
              AND t.user.id = :userId
            """)
    Optional<Transaction> findByIdAndUserIdWithDetails(
            @Param("id") Long id,
            @Param("userId") Long userId
    );

    /** Lançamentos da pessoa com estes ids, para reordenar um dia (#160). */
    @Query("SELECT t FROM Transaction t WHERE t.user.id = :userId AND t.id IN :ids")
    List<Transaction> findAllByUserIdAndIdIn(@Param("userId") Long userId, @Param("ids") java.util.Collection<Long> ids);

    @Query("""
            SELECT t FROM Transaction t
            JOIN FETCH t.category c
            LEFT JOIN FETCH t.subcategory s
            LEFT JOIN FETCH t.financialAccount fa
            LEFT JOIN FETCH t.installmentPurchase ip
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

    /** Trava a compra para registrar estorno sem passar do valor em pedidos simultâneos. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT t FROM Transaction t
            JOIN FETCH t.category c
            LEFT JOIN FETCH t.subcategory s
            LEFT JOIN FETCH t.financialAccount fa
            LEFT JOIN FETCH t.installmentPurchase ip
            WHERE t.id = :id AND t.user.id = :userId
            """)
    Optional<Transaction> findForUpdate(@Param("id") Long id, @Param("userId") Long userId);

    @Query("""
            SELECT COALESCE(SUM(t.amount), 0) FROM Transaction t
            WHERE t.refundOf.id = :purchaseId
              AND t.status <> com.nexofinance.backend.domain.transaction.TransactionStatus.CANCELED
            """)
    java.math.BigDecimal sumActiveRefunds(@Param("purchaseId") Long purchaseId);

    /** Total estornado de cada compra da lista: [id da compra, total]. */
    @Query("""
            SELECT t.refundOf.id, SUM(t.amount) FROM Transaction t
            WHERE t.refundOf.id IN :purchaseIds
              AND t.status <> com.nexofinance.backend.domain.transaction.TransactionStatus.CANCELED
            GROUP BY t.refundOf.id
            """)
    java.util.List<Object[]> sumActiveRefundsByPurchase(@Param("purchaseIds") java.util.Collection<Long> purchaseIds);

    @Query("""
            SELECT t FROM Transaction t
            JOIN FETCH t.category c
            WHERE t.refundOf.id = :purchaseId
              AND t.status <> com.nexofinance.backend.domain.transaction.TransactionStatus.CANCELED
            """)
    java.util.List<Transaction> findActiveRefunds(@Param("purchaseId") Long purchaseId);

    /** Total estornado de cada compra da lista (estornos não cancelados). */
    default java.util.Map<Long, java.math.BigDecimal> refundTotals(java.util.Collection<Transaction> transactions) {
        java.util.List<Long> ids = transactions.stream().filter(t -> !t.isRefund()).map(Transaction::getId).toList();
        if (ids.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Map<Long, java.math.BigDecimal> totals = new java.util.HashMap<>();
        for (Object[] row : sumActiveRefundsByPurchase(ids)) {
            totals.put((Long) row[0], (java.math.BigDecimal) row[1]);
        }
        return totals;
    }

    /** Compra parcelada do lançamento, sem carregá-lo: para travar a compra antes da parcela (#183). */
    @Query("SELECT t.installmentPurchase.id FROM Transaction t WHERE t.id = :id AND t.user.id = :userId AND t.installmentPurchase IS NOT NULL")
    Optional<Long> findInstallmentPurchaseId(@Param("id") Long id, @Param("userId") Long userId);

    /** Todas as parcelas de uma compra parcelada (inclusive canceladas), em ordem. */
    @Query("""
            SELECT t FROM Transaction t
            JOIN FETCH t.category c
            LEFT JOIN FETCH t.subcategory s
            LEFT JOIN FETCH t.financialAccount fa
            LEFT JOIN FETCH t.installmentPurchase ip
            WHERE ip.id = :purchaseId
            ORDER BY t.installmentNumber ASC, t.id ASC
            """)
    java.util.List<Transaction> findInstallments(@Param("purchaseId") Long purchaseId);

    @Query("""
            SELECT COUNT(t) > 0 FROM Transaction t
            WHERE t.refundOf.installmentPurchase.id = :purchaseId
              AND t.status <> com.nexofinance.backend.domain.transaction.TransactionStatus.CANCELED
            """)
    boolean hasActiveRefundsInInstallments(@Param("purchaseId") Long purchaseId);

    // ===== Gasto planejado (#187) =====

    /** Planejados ainda no teto de um mês que já acabou. */
    @Query("""
            SELECT t FROM Transaction t JOIN FETCH t.category
            WHERE t.user.id = :userId AND t.planned = true AND t.planReleased = false
              AND t.status <> com.nexofinance.backend.domain.transaction.TransactionStatus.CANCELED
              AND t.planningMonth < :currentMonth
            """)
    java.util.List<Transaction> findPlansToRelease(@Param("userId") Long userId, @Param("currentMonth") String currentMonth);

    /** Planejados ainda não confirmados do mês anterior e do atual, para a pergunta do fim do mês. */
    @Query("""
            SELECT t FROM Transaction t
            JOIN FETCH t.category c
            LEFT JOIN FETCH t.subcategory s
            LEFT JOIN FETCH t.financialAccount fa
            WHERE t.user.id = :userId AND t.planned = true
              AND t.status <> com.nexofinance.backend.domain.transaction.TransactionStatus.CANCELED
              AND t.planningMonth BETWEEN :previousMonth AND :currentMonth
            ORDER BY t.referenceDate, t.id
            """)
    java.util.List<Transaction> findPlannedToAsk(@Param("userId") Long userId, @Param("previousMonth") String previousMonth,
                                                 @Param("currentMonth") String currentMonth);

    // ===== Repetições (#125) =====

    /** Ocorrências a pagar de uma repetição, a partir de um mês, que não foram editadas à mão. */
    @Query("""
            SELECT t.id FROM Transaction t
            WHERE t.recurringTransaction.id = :recurringId
              AND t.status = com.nexofinance.backend.domain.transaction.TransactionStatus.PENDING
              AND t.manuallyEdited = false
              AND t.recurrenceMonth >= :fromMonth
            ORDER BY t.recurrenceMonth
            """)
    List<Long> findRecurringToSync(@Param("recurringId") Long recurringId, @Param("fromMonth") String fromMonth);

    /** Ocorrências ainda a pagar de uma repetição com data a partir de {@code fromDate}. */
    @Query("""
            SELECT t.id FROM Transaction t
            WHERE t.recurringTransaction.id = :recurringId
              AND t.status = com.nexofinance.backend.domain.transaction.TransactionStatus.PENDING
              AND t.referenceDate >= :fromDate
            """)
    List<Long> findRecurringPendingFrom(@Param("recurringId") Long recurringId, @Param("fromDate") java.time.LocalDate fromDate);

    /** Mês de cada ocorrência (para saber quais passaram do novo fim). */
    @Query("SELECT t.recurrenceMonth FROM Transaction t WHERE t.id = :id")
    String findRecurrenceMonth(@Param("id") Long id);
}
