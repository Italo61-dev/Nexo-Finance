package com.nexofinance.backend.domain.card;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface InvoicePaymentRepository extends JpaRepository<InvoicePayment, Long> {

    @Query("SELECT p FROM InvoicePayment p WHERE p.invoice.id = :invoiceId ORDER BY p.paymentDate ASC, p.id ASC")
    List<InvoicePayment> findByInvoiceId(@Param("invoiceId") Long invoiceId);

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM InvoicePayment p WHERE p.invoice.id = :invoiceId")
    BigDecimal sumByInvoiceId(@Param("invoiceId") Long invoiceId);

    @Query("SELECT p FROM InvoicePayment p JOIN FETCH p.invoice i WHERE p.id = :id AND p.user.id = :userId AND i.card.account.id = :accountId")
    Optional<InvoicePayment> findOwned(@Param("id") Long id, @Param("userId") Long userId, @Param("accountId") Long accountId);
}
