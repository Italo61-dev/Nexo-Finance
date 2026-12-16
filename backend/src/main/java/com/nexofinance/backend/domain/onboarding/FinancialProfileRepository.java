package com.nexofinance.backend.domain.onboarding;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface FinancialProfileRepository extends JpaRepository<FinancialProfile, Long> {

    Optional<FinancialProfile> findByUser_Id(Long userId);

    /**
     * Locks the user's profile row so concurrent onboarding submissions for the same user are serialized.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT profile FROM FinancialProfile profile WHERE profile.user.id = :userId")
    Optional<FinancialProfile> findByUserIdForUpdate(@Param("userId") Long userId);
}
