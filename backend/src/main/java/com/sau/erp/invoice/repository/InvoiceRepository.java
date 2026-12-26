package com.sau.erp.invoice.repository;

import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceDirection;
import com.sau.erp.invoice.domain.InvoiceStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id = :id")
    Optional<Invoice> lockById(@Param("id") Long id);

    @Query("""
            select i from Invoice i
            where i.direction = :direction and i.status in :statuses
              and (:partyId = 0 or i.partyId = :partyId)
              and (:q = '' or lower(coalesce(i.invoiceNo, '')) like :q)
            """)
    Page<Invoice> search(@Param("direction") InvoiceDirection direction,
                         @Param("statuses") Collection<InvoiceStatus> statuses,
                         @Param("partyId") long partyId,
                         @Param("q") String q,
                         Pageable pageable);
}
