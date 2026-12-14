package com.sau.erp.invoice.repository;

import com.sau.erp.invoice.domain.InvoiceSeries;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface InvoiceSeriesRepository extends JpaRepository<InvoiceSeries, Long> {

    /** Numara verirken seri satırı kilitlenir: aynı anda onaylanan faturalar aynı numarayı alamaz (BR-03). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from InvoiceSeries s where s.prefix = :prefix and s.year = :year")
    Optional<InvoiceSeries> findForUpdate(@Param("prefix") String prefix, @Param("year") short year);
}
