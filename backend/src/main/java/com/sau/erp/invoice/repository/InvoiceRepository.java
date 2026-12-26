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

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id = :id")
    Optional<Invoice> lockById(@Param("id") Long id);

    /**
     * Fatura listesi. q: {@link com.sau.erp.common.text.SearchPatterns#contains} deseni ("%" = filtre yok);
     * fatura no, cari kodu, unvanı veya ad-soyadında aranır. Tarih aralığı fatura tarihine göre, iki uç dahil.
     */
    @Query("""
            select i from Invoice i
            where i.direction = :direction and i.status in :statuses
              and (:partyId = 0 or i.partyId = :partyId)
              and i.issueDate between :from and :to
              and (:q = '%'
                   or lower(coalesce(i.invoiceNo, '')) like :q escape '!'
                   or exists (select p.id from Party p where p.id = i.partyId
                              and (lower(p.code) like :q escape '!'
                                   or lower(coalesce(p.title, '')) like :q escape '!'
                                   or lower(concat(coalesce(p.firstName, ''), ' ', coalesce(p.lastName, ''))) like :q escape '!')))
            """)
    Page<Invoice> search(@Param("direction") InvoiceDirection direction,
                         @Param("statuses") Collection<InvoiceStatus> statuses,
                         @Param("partyId") long partyId,
                         @Param("from") LocalDate from,
                         @Param("to") LocalDate to,
                         @Param("q") String q,
                         Pageable pageable);
}
