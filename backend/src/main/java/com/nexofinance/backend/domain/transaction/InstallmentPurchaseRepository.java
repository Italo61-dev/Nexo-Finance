package com.nexofinance.backend.domain.transaction;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InstallmentPurchaseRepository extends JpaRepository<InstallmentPurchase, Long> {
}
