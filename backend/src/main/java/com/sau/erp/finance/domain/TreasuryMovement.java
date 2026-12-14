package com.sau.erp.finance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Kasa/banka hareketi. Değiştirilemez (BR-09); iptal ters kayıtla. Tablo: treasury_movement */
@Entity
@Immutable
@Table(name = "treasury_movement")
public class TreasuryMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "treasury_account_id", nullable = false)
    private Long accountId;

    @Column(name = "movement_date", nullable = false)
    private LocalDate movementDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, length = 15)
    private TreasuryMovementType movementType;

    @Column(name = "amount_in", nullable = false, precision = 18, scale = 2)
    private BigDecimal amountIn;

    @Column(name = "amount_out", nullable = false, precision = 18, scale = 2)
    private BigDecimal amountOut;

    @Column(length = 500)
    private String description;

    @Column(name = "payment_id")
    private Long paymentId;

    @Column(name = "cheque_id")
    private Long chequeId;

    @Column(name = "transfer_group")
    private UUID transferGroup;

    @Column(name = "reversal_of_id")
    private Long reversalOfId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by")
    private Long createdBy;

    protected TreasuryMovement() {
    }

    /** amount pozitif: giriş; negatif: çıkış. */
    public TreasuryMovement(Long accountId, LocalDate date, TreasuryMovementType type, BigDecimal signedAmount,
                            String description, Long paymentId, Long chequeId, UUID transferGroup, Long createdBy) {
        if (signedAmount == null || signedAmount.signum() == 0) {
            throw new IllegalArgumentException("Tutar sıfır olamaz");
        }
        this.accountId = accountId;
        this.movementDate = date;
        this.movementType = type;
        this.amountIn = signedAmount.signum() > 0 ? signedAmount : BigDecimal.ZERO;
        this.amountOut = signedAmount.signum() < 0 ? signedAmount.negate() : BigDecimal.ZERO;
        this.description = description;
        this.paymentId = paymentId;
        this.chequeId = chequeId;
        this.transferGroup = transferGroup;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    public TreasuryMovement reversal(LocalDate date, String description, Long userId) {
        TreasuryMovement m = new TreasuryMovement(accountId, date, TreasuryMovementType.REVERSAL,
                amountOut.subtract(amountIn), description, paymentId, chequeId, transferGroup, userId);
        m.reversalOfId = id;
        return m;
    }

    public BigDecimal signedAmount() {
        return amountIn.subtract(amountOut);
    }

    public Long getId() { return id; }
    public Long getAccountId() { return accountId; }
    public LocalDate getMovementDate() { return movementDate; }
    public TreasuryMovementType getMovementType() { return movementType; }
    public BigDecimal getAmountIn() { return amountIn; }
    public BigDecimal getAmountOut() { return amountOut; }
    public String getDescription() { return description; }
    public Long getPaymentId() { return paymentId; }
    public Long getChequeId() { return chequeId; }
    public UUID getTransferGroup() { return transferGroup; }
    public Long getReversalOfId() { return reversalOfId; }
}
