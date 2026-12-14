package com.sau.erp.finance.repository;

import com.sau.erp.finance.domain.PaymentAllocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface PaymentAllocationRepository extends JpaRepository<PaymentAllocation, Long> {

    List<PaymentAllocation> findByPaymentIdOrderByIdAsc(Long paymentId);

    Optional<PaymentAllocation> findByPaymentIdAndInvoiceId(Long paymentId, Long invoiceId);

    @Query("select coalesce(sum(a.amount), 0) from PaymentAllocation a where a.invoiceId = :invoiceId")
    BigDecimal allocatedToInvoice(@Param("invoiceId") Long invoiceId);

    @Query("select coalesce(sum(a.amount), 0) from PaymentAllocation a where a.paymentId = :paymentId")
    BigDecimal allocatedFromPayment(@Param("paymentId") Long paymentId);

    void deleteByPaymentId(Long paymentId);
}
