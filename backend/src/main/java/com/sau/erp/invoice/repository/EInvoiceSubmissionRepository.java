package com.sau.erp.invoice.repository;

import com.sau.erp.invoice.domain.EInvoiceSubmission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EInvoiceSubmissionRepository extends JpaRepository<EInvoiceSubmission, Long> {

    List<EInvoiceSubmission> findByInvoiceIdOrderByAttemptNoAsc(Long invoiceId);

    long countByInvoiceId(Long invoiceId);
}
