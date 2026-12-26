package com.sau.erp.invoice.repository;

import com.sau.erp.invoice.domain.EInvoiceSubmission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EInvoiceSubmissionRepository extends JpaRepository<EInvoiceSubmission, Long> {

    List<EInvoiceSubmission> findByInvoiceIdOrderByAttemptNoAsc(Long invoiceId);

    long countByInvoiceId(Long invoiceId);

    boolean existsByInvoiceIdAndStatus(Long invoiceId, EInvoiceSubmission.Status status);

    Optional<EInvoiceSubmission> findFirstByInvoiceIdOrderByAttemptNoDesc(Long invoiceId);

    /** Sonucu belirsiz veya alıcıya henüz ulaşmamış faturalar; en uzun süredir sorgulanmayan önce. */
    @Query(value = """
            select i.id from invoice i
            join einvoice_submission s on s.invoice_id = i.id
             and s.attempt_no = (select max(m.attempt_no) from einvoice_submission m where m.invoice_id = i.id)
            where i.direction = 'SALES' and (s.status = 'PENDING' or i.status = 'SENT')
            order by s.checked_at nulls first, i.id limit :max
            """, nativeQuery = true)
    List<Long> findOpenInvoiceIds(@Param("max") int max);
}
