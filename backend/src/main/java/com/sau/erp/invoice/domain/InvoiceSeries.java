package com.sau.erp.invoice.domain;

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

import java.time.LocalDate;

/** Fatura numara serisi: önek + yıl başına bir satır (BR-03). */
@Entity
@Table(name = "invoice_series")
public class InvoiceSeries {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String prefix;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_kind", nullable = false, length = 20)
    private DocumentKind documentKind;

    @Column(nullable = false)
    private Short year;

    @Column(name = "last_number", nullable = false)
    private Long lastNumber = 0L;

    @Column(name = "last_issue_date")
    private LocalDate lastIssueDate;

    @Column(name = "is_default", nullable = false)
    private boolean defaultSeries = true;

    @Version
    @Column(nullable = false)
    private Integer version;

    protected InvoiceSeries() {
    }

    public InvoiceSeries(String prefix, DocumentKind kind, int year) {
        this.prefix = prefix;
        this.documentKind = kind;
        this.year = (short) year;
    }

    /**
     * Sıradaki numarayı verir: önek + yıl + 9 hane (16 karakter). Fatura tarihi serideki son faturanın
     * tarihinden önce olamaz (BR-04); bu kontrol çağıran tarafta yapılır.
     */
    public String next(LocalDate issueDate) {
        lastNumber = lastNumber + 1;
        lastIssueDate = issueDate;
        return String.format("%s%04d%09d", prefix, (int) year, lastNumber);
    }

    public Long getId() { return id; }
    public String getPrefix() { return prefix; }
    public DocumentKind getDocumentKind() { return documentKind; }
    public int getYear() { return year; }
    public Long getLastNumber() { return lastNumber; }
    public LocalDate getLastIssueDate() { return lastIssueDate; }
}
