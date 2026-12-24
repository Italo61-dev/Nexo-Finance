package com.nexofinance.backend.domain.pot;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PotMovementRepository extends JpaRepository<PotMovement, Long> {

    List<PotMovement> findTop50ByPot_IdOrderByMovementDateDescIdDesc(Long potId);
}
