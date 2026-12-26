package com.sau.erp.finance.repository;

import com.sau.erp.finance.domain.ExchangeDifference;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ExchangeDifferenceRepository extends JpaRepository<ExchangeDifference, Long> {

    List<ExchangeDifference> findByPaymentIdAndCancelledAtIsNullOrderByIdAsc(Long paymentId);

    /** Karar verme ile kapama kaldırma aynı anda çalışırsa sıraya girsin diye satır kilitlenir. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from ExchangeDifference d where d.paymentId = :paymentId and d.cancelledAt is null order by d.id")
    List<ExchangeDifference> lockActive(@Param("paymentId") Long paymentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from ExchangeDifference d where d.id = :id and d.cancelledAt is null")
    Optional<ExchangeDifference> lockById(@Param("id") Long id);
}
