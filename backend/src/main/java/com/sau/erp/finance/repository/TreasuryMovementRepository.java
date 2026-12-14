package com.sau.erp.finance.repository;

import com.sau.erp.finance.domain.TreasuryMovement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface TreasuryMovementRepository extends JpaRepository<TreasuryMovement, Long> {

    @Query("select coalesce(sum(m.amountIn - m.amountOut), 0) from TreasuryMovement m where m.accountId = :accountId")
    BigDecimal balance(@Param("accountId") Long accountId);

    @Query("""
            select coalesce(sum(m.amountIn - m.amountOut), 0) from TreasuryMovement m
            where m.accountId = :accountId and m.movementDate < :before
            """)
    BigDecimal balanceBefore(@Param("accountId") Long accountId, @Param("before") LocalDate before);

    List<TreasuryMovement> findByAccountIdAndMovementDateBetweenOrderByMovementDateAscIdAsc(Long accountId,
                                                                                         LocalDate from, LocalDate to);

    List<TreasuryMovement> findByPaymentIdAndReversalOfIdIsNull(Long paymentId);
}
