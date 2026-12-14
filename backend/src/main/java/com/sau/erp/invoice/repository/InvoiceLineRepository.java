package com.sau.erp.invoice.repository;

import com.sau.erp.invoice.domain.InvoiceLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;

public interface InvoiceLineRepository extends JpaRepository<InvoiceLine, Long> {

    /** Bir satış satırı için (iptal/ret edilmemiş) iade faturalarındaki toplam miktar; düzenlenen fatura hariç. */
    @Query("""
            select coalesce(sum(l.quantity), 0) from InvoiceLine l
            where l.originalLineId = :lineId
              and l.invoice.status not in (com.sau.erp.invoice.domain.InvoiceStatus.CANCELLED,
                                           com.sau.erp.invoice.domain.InvoiceStatus.REJECTED)
              and l.invoice.id <> :excludeInvoiceId
            """)
    BigDecimal returnedQuantity(@Param("lineId") Long lineId, @Param("excludeInvoiceId") long excludeInvoiceId);
}
