package com.sau.erp.invoice.domain;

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

/** Fatura durum değişikliği tarihçesi (FKS-06). */
@Entity
@Immutable
@Table(name = "invoice_status_history")
public class InvoiceStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "invoice_id", nullable = false)
    private Long invoiceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 15)
    private InvoiceStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 15)
    private InvoiceStatus toStatus;

    @Column(length = 500)
    private String note;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    @Column(name = "changed_by")
    private Long changedBy;

    protected InvoiceStatusHistory() {
    }

    public InvoiceStatusHistory(Long invoiceId, InvoiceStatus from, InvoiceStatus to, String note, Long userId) {
        this.invoiceId = invoiceId;
        this.fromStatus = from;
        this.toStatus = to;
        this.note = note == null || note.length() <= 500 ? note : note.substring(0, 500);
        this.changedAt = Instant.now();
        this.changedBy = userId;
    }

    public Long getId() { return id; }
    public InvoiceStatus getFromStatus() { return fromStatus; }
    public InvoiceStatus getToStatus() { return toStatus; }
    public String getNote() { return note; }
    public Instant getChangedAt() { return changedAt; }
    public Long getChangedBy() { return changedBy; }
}
