package com.sau.erp.finance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Tahsilat veya ödeme fişi (FIN-02). Tablo: payment */
@Entity
@Table(name = "payment")
public class Payment {

    public enum Status { POSTED, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_no", nullable = false, unique = true, length = 30)
    private String paymentNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private PaymentDirection direction;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PaymentMethod method;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "treasury_account_id")
    private Long accountId;

    @Column(name = "cheque_id")
    private Long chequeId;

    @Column(name = "payment_date", nullable = false)
    private LocalDate paymentDate;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Column(name = "exchange_rate", nullable = false, precision = 18, scale = 6)
    private BigDecimal exchangeRate;

    @Column(length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status = Status.POSTED;

    @Column(name = "is_advance", nullable = false)
    private boolean advance;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Version
    @Column(nullable = false)
    private Integer version;

    protected Payment() {
    }

    public Payment(String paymentNo, PaymentDirection direction, PaymentMethod method, Long partyId, Long accountId,
                   Long chequeId, LocalDate paymentDate, BigDecimal amount, String currencyCode, BigDecimal exchangeRate,
                   String description, Long createdBy) {
        this.paymentNo = paymentNo;
        this.direction = direction;
        this.method = method;
        this.partyId = partyId;
        this.accountId = accountId;
        this.chequeId = chequeId;
        this.paymentDate = paymentDate;
        this.amount = amount;
        this.currencyCode = currencyCode;
        this.exchangeRate = exchangeRate;
        this.description = description;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    public void cancel() {
        this.status = Status.CANCELLED;
    }

    public void markAdvance(boolean advance) {
        this.advance = advance;
    }

    public Long getId() { return id; }
    public String getPaymentNo() { return paymentNo; }
    public PaymentDirection getDirection() { return direction; }
    public PaymentMethod getMethod() { return method; }
    public Long getPartyId() { return partyId; }
    public Long getAccountId() { return accountId; }
    public Long getChequeId() { return chequeId; }
    public LocalDate getPaymentDate() { return paymentDate; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrencyCode() { return currencyCode; }
    public BigDecimal getExchangeRate() { return exchangeRate; }
    public String getDescription() { return description; }
    public Status getStatus() { return status; }
    public boolean isAdvance() { return advance; }
    public Instant getCreatedAt() { return createdAt; }
    public Integer getVersion() { return version; }
}
