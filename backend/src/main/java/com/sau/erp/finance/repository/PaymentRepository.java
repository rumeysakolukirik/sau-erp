package com.sau.erp.finance.repository;

import com.sau.erp.finance.domain.Payment;
import com.sau.erp.finance.domain.PaymentDirection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Query("""
            select p from Payment p
            where p.direction in :directions and p.status in :statuses
              and (:partyId = 0 or p.partyId = :partyId)
            """)
    Page<Payment> search(@Param("directions") Collection<PaymentDirection> directions,
                         @Param("statuses") Collection<Payment.Status> statuses,
                         @Param("partyId") long partyId, Pageable pageable);

    /** Bir çek/senetle yapılmış, belirtilen yön ve durumdaki fişler (karşılıksız çekte kapamayı kaldırmak için). */
    List<Payment> findByChequeIdAndDirectionAndStatus(Long chequeId, PaymentDirection direction, Payment.Status status);

    @Query(value = "select nextval('payment_collection_no_seq')", nativeQuery = true)
    long nextCollectionNumber();

    @Query(value = "select nextval('payment_payment_no_seq')", nativeQuery = true)
    long nextPaymentNumber();
}
