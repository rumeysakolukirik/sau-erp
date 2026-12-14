package com.sau.erp.finance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Cari mutabakat (CAR-09). Tablo: reconciliation */
@Entity
@Table(name = "reconciliation")
public class Reconciliation {

    public enum Status { DRAFT, SENT, CONFIRMED, DISPUTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal balance;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status = Status.SENT;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "responded_at")
    private Instant respondedAt;

    @Column(name = "counterparty_balance", precision = 18, scale = 2)
    private BigDecimal counterpartyBalance;

    @Column(length = 1000)
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "responded_by")
    private Long respondedBy;

    protected Reconciliation() {
    }

    public Reconciliation(Long partyId, LocalDate periodEnd, BigDecimal balance, String currencyCode, Long createdBy) {
        this.partyId = partyId;
        this.periodEnd = periodEnd;
        this.balance = balance;
        this.currencyCode = currencyCode;
        this.createdAt = Instant.now();
        this.sentAt = this.createdAt;
        this.createdBy = createdBy;
    }

    public void respond(boolean confirmed, BigDecimal counterpartyBalance, String note, Long userId) {
        this.status = confirmed ? Status.CONFIRMED : Status.DISPUTED;
        this.counterpartyBalance = counterpartyBalance;
        this.note = note;
        this.respondedAt = Instant.now();
        this.respondedBy = userId;
    }

    public Long getId() { return id; }
    public Long getPartyId() { return partyId; }
    public LocalDate getPeriodEnd() { return periodEnd; }
    public BigDecimal getBalance() { return balance; }
    public String getCurrencyCode() { return currencyCode; }
    public Status getStatus() { return status; }
    public Instant getSentAt() { return sentAt; }
    public Instant getRespondedAt() { return respondedAt; }
    public BigDecimal getCounterpartyBalance() { return counterpartyBalance; }
    public String getNote() { return note; }
}
