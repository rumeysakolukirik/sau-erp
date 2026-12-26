package com.sau.erp.finance.repository;

import com.sau.erp.finance.domain.Payment;
import com.sau.erp.finance.domain.PaymentDirection;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /** Aynı fişin kapamalarını değiştiren işlemleri sıraya sokar (BR-10). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    Optional<Payment> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select p from Payment p
            where p.direction in :directions and p.status in :statuses
              and (:partyId = 0 or p.partyId = :partyId)
            """)
    Page<Payment> search(@Param("directions") Collection<PaymentDirection> directions,
                         @Param("statuses") Collection<Payment.Status> statuses,
                         @Param("partyId") long partyId, Pageable pageable);

    @Query(value = "select nextval('payment_collection_no_seq')", nativeQuery = true)
    long nextCollectionNumber();

    @Query(value = "select nextval('payment_payment_no_seq')", nativeQuery = true)
    long nextPaymentNumber();
}
