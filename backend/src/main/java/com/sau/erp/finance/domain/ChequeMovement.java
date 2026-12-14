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

import java.time.Instant;
import java.time.LocalDate;

/** Çek/senet durum geçişi tarihçesi. Tablo: cheque_movement */
@Entity
@Immutable
@Table(name = "cheque_movement")
public class ChequeMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "cheque_id", nullable = false)
    private Long chequeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 15)
    private ChequeStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 15)
    private ChequeStatus toStatus;

    @Column(name = "movement_date", nullable = false)
    private LocalDate movementDate;

    @Column(name = "party_id")
    private Long partyId;

    @Column(name = "treasury_account_id")
    private Long accountId;

    @Column(length = 500)
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by")
    private Long createdBy;

    protected ChequeMovement() {
    }

    public ChequeMovement(Long chequeId, ChequeStatus from, ChequeStatus to, LocalDate date, Long partyId,
                          Long accountId, String note, Long createdBy) {
        this.chequeId = chequeId;
        this.fromStatus = from;
        this.toStatus = to;
        this.movementDate = date;
        this.partyId = partyId;
        this.accountId = accountId;
        this.note = note;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    public ChequeStatus getFromStatus() { return fromStatus; }
    public ChequeStatus getToStatus() { return toStatus; }
    public LocalDate getMovementDate() { return movementDate; }
    public Long getPartyId() { return partyId; }
    public Long getAccountId() { return accountId; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }
}
