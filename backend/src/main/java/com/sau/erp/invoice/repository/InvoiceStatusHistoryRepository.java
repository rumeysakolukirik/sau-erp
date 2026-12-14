package com.sau.erp.invoice.repository;

import com.sau.erp.invoice.domain.InvoiceStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InvoiceStatusHistoryRepository extends JpaRepository<InvoiceStatusHistory, Long> {

    List<InvoiceStatusHistory> findByInvoiceIdOrderByIdAsc(Long invoiceId);
}
