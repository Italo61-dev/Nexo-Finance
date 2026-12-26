package com.nexofinance.backend.domain.transaction;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InstallmentPurchaseRepository extends JpaRepository<InstallmentPurchase, Long> {

    /** Trava a compra parcelada: estornos de parcelas dela, ao mesmo tempo, passam um de cada vez (#183). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM InstallmentPurchase p WHERE p.id = :id")
    java.util.Optional<InstallmentPurchase> lockById(@Param("id") Long id);
}
