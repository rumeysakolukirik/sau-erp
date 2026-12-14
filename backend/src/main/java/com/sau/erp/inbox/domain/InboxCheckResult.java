package com.sau.erp.inbox.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "inbox_check_result")
public class InboxCheckResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "inbox_document_id", nullable = false)
    private InboxDocument document;

    @Enumerated(EnumType.STRING)
    @Column(name = "check_code", nullable = false, length = 30)
    private CheckCode checkCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 4)
    private CheckOutcome result;

    @Column(length = 500)
    private String message;

    @Column(name = "checked_at", nullable = false)
    private Instant checkedAt;

    protected InboxCheckResult() {
    }

    public InboxCheckResult(CheckCode code, CheckOutcome result, String message) {
        this.checkCode = code;
        this.result = result;
        this.message = message == null || message.length() <= 500 ? message : message.substring(0, 500);
        this.checkedAt = Instant.now();
    }

    void attachTo(InboxDocument document) {
        this.document = document;
    }

    public Long getId() { return id; }
    public CheckCode getCheckCode() { return checkCode; }
    public CheckOutcome getResult() { return result; }
    public String getMessage() { return message; }
    public Instant getCheckedAt() { return checkedAt; }
}
