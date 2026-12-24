package com.nexofinance.backend.domain.pot;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AccountPotRepository extends JpaRepository<AccountPot, Long> {

    @Query("SELECT p FROM AccountPot p WHERE p.account.user.id = :userId ORDER BY LOWER(p.name)")
    List<AccountPot> findAllOfUser(@Param("userId") Long userId);

    @Query("SELECT p FROM AccountPot p WHERE p.account.id = :accountId ORDER BY LOWER(p.name)")
    List<AccountPot> findAllOfAccount(@Param("accountId") Long accountId);

    @Query("SELECT p FROM AccountPot p WHERE p.id = :id AND p.account.id = :accountId AND p.account.user.id = :userId")
    Optional<AccountPot> findOwned(@Param("id") Long id, @Param("accountId") Long accountId, @Param("userId") Long userId);

    boolean existsByAccount_Id(Long accountId);
}
