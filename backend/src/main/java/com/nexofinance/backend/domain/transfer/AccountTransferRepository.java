package com.nexofinance.backend.domain.transfer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AccountTransferRepository extends JpaRepository<AccountTransfer, Long> {

    @Query("""
            SELECT t FROM AccountTransfer t JOIN FETCH t.fromAccount JOIN FETCH t.toAccount
            WHERE t.user.id = :userId AND t.transferDate >= :from AND t.transferDate < :until
            ORDER BY t.transferDate DESC, t.id DESC
            """)
    List<AccountTransfer> findInPeriod(@Param("userId") Long userId, @Param("from") LocalDate from, @Param("until") LocalDate until);

    @Query("""
            SELECT t FROM AccountTransfer t JOIN FETCH t.fromAccount JOIN FETCH t.toAccount
            WHERE t.id = :id AND t.user.id = :userId
            """)
    Optional<AccountTransfer> findOwned(@Param("id") Long id, @Param("userId") Long userId);
}
