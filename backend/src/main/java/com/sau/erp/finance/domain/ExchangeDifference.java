package com.sau.erp.finance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/** Dövizli faturanın farklı kurdan kapanmasıyla doğan TL fark (BR-27). Tablo: exchange_difference */
@Entity
@Table(name = "exchange_difference")
public class ExchangeDifference {

    /** Kur farkı faturası gerekip gerekmediğine muhasebe karar verir. */
    public enum Decision { PENDING, INVOICE, NO_INVOICE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_id", nullable = false)
    private Long paymentId;

    @Column(name = "invoice_id", nullable = false)
    private Long invoiceId;

    @Column(name = "party_transaction_id", nullable = false)
    private Long partyTransactionId;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "invoice_rate", nullable = false, precision = 18, scale = 6)
    private BigDecimal invoiceRate;

    @Column(name = "payment_rate", nullable = false, precision = 18, scale = 6)
    private BigDecimal paymentRate;

    /** Artı: lehimize (cariye borç). Eksi: aleyhimize (cariye alacak). */
    @Column(name = "difference_try", nullable = false, precision = 18, scale = 2)
    private BigDecimal differenceTry;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Decision decision = Decision.PENDING;

    @Column(name = "decision_note", length = 300)
    private String decisionNote;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ExchangeDifference() {
    }

    public ExchangeDifference(Long paymentId, Long invoiceId, Long partyTransactionId, BigDecimal amount,
                              BigDecimal invoiceRate, BigDecimal paymentRate, BigDecimal differenceTry) {
        this.paymentId = paymentId;
        this.invoiceId = invoiceId;
        this.partyTransactionId = partyTransactionId;
        this.amount = amount;
        this.invoiceRate = invoiceRate;
        this.paymentRate = paymentRate;
        this.differenceTry = differenceTry;
        this.createdAt = Instant.now();
    }

    public void decide(Decision decision, String note, Long userId) {
        this.decision = decision;
        this.decisionNote = note;
        this.decidedAt = Instant.now();
        this.decidedBy = userId;
    }

    public void cancel() {
        this.cancelledAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getPaymentId() { return paymentId; }
    public Long getInvoiceId() { return invoiceId; }
    public Long getPartyTransactionId() { return partyTransactionId; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getInvoiceRate() { return invoiceRate; }
    public BigDecimal getPaymentRate() { return paymentRate; }
    public BigDecimal getDifferenceTry() { return differenceTry; }
    public Decision getDecision() { return decision; }
    public String getDecisionNote() { return decisionNote; }
    public Instant getDecidedAt() { return decidedAt; }
    public Long getDecidedBy() { return decidedBy; }
    public Instant getCancelledAt() { return cancelledAt; }
}
