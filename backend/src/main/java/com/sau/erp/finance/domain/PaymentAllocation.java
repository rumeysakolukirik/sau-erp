package com.sau.erp.finance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/** Fatura kapama: bir tahsilat/ödemenin bir faturaya dağıtılan kısmı (FIN-04). Tablo: payment_allocation */
@Entity
@Table(name = "payment_allocation")
public class PaymentAllocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_id", nullable = false)
    private Long paymentId;

    @Column(name = "invoice_id", nullable = false)
    private Long invoiceId;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "allocated_at", nullable = false)
    private Instant allocatedAt;

    @Column(name = "allocated_by")
    private Long allocatedBy;

    protected PaymentAllocation() {
    }

    public PaymentAllocation(Long paymentId, Long invoiceId, BigDecimal amount, Long allocatedBy) {
        this.paymentId = paymentId;
        this.invoiceId = invoiceId;
        this.amount = amount;
        this.allocatedAt = Instant.now();
        this.allocatedBy = allocatedBy;
    }

    public void add(BigDecimal more) {
        this.amount = this.amount.add(more);
    }

    public Long getId() { return id; }
    public Long getPaymentId() { return paymentId; }
    public Long getInvoiceId() { return invoiceId; }
    public BigDecimal getAmount() { return amount; }
    public Instant getAllocatedAt() { return allocatedAt; }
}
