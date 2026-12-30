package com.sau.erp.invoice.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Fatura başlığı (satış ve alış ortak). Tablo: invoice */
@Entity
@Table(name = "invoice")
public class Invoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private InvoiceDirection direction;

    @Column(name = "invoice_no", length = 30)
    private String invoiceNo;

    @Column
    private UUID ettn;

    @Column(name = "series_id")
    private Long seriesId;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_kind", length = 20)
    private DocumentKind documentKind;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private InvoiceProfile profile;

    @Enumerated(EnumType.STRING)
    @Column(name = "invoice_type", nullable = false, length = 20)
    private InvoiceType invoiceType = InvoiceType.SATIS;

    /** Satış faturasını düzenleyen şirketin onay anındaki bilgi sürümü (TAN-01). */
    @Column(name = "company_id")
    private Long companyId;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "billing_address_id")
    private Long billingAddressId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @Column(name = "issue_time")
    private LocalTime issueTime;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode = "TRY";

    @Column(name = "exchange_rate", nullable = false, precision = 18, scale = 6)
    private BigDecimal exchangeRate = BigDecimal.ONE;

    @Column(name = "line_extension_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal lineExtensionAmount = BigDecimal.ZERO;

    @Column(name = "discount_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal discountTotal = BigDecimal.ZERO;

    @Column(name = "tax_exclusive_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal taxExclusiveAmount = BigDecimal.ZERO;

    @Column(name = "vat_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal vatTotal = BigDecimal.ZERO;

    @Column(name = "withholding_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal withholdingTotal = BigDecimal.ZERO;

    @Column(name = "payable_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal payableAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private InvoiceStatus status = InvoiceStatus.DRAFT;

    @Column(name = "original_invoice_id")
    private Long originalInvoiceId;

    /** Alış faturası: gelen kutusundaki kaynak belge (FKB-08). */
    @Column(name = "inbox_document_id")
    private Long inboxDocumentId;

    @Column(columnDefinition = "text")
    private String notes;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** Doluysa karşı taraf faturaya itiraz etmiştir; otomatik hatırlatma gitmez (BR-24). */
    @Column(name = "disputed_at")
    private Instant disputedAt;

    @Column(name = "dispute_note", length = 500)
    private String disputeNote;

    @Version
    @Column(nullable = false)
    private Integer version;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo ASC")
    private List<InvoiceLine> lines = new ArrayList<>();

    /** Faturaya aktarılan irsaliyeler (invoice_despatch, FKS-11). */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "invoice_despatch", joinColumns = @JoinColumn(name = "invoice_id"))
    @Column(name = "despatch_id", nullable = false)
    private Set<Long> despatchIds = new LinkedHashSet<>();

    protected Invoice() {
    }

    public Invoice(InvoiceDirection direction, InvoiceType type, Long createdBy) {
        this.direction = direction;
        this.invoiceType = type;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
        this.updatedAt = this.createdAt;
        this.updatedBy = createdBy;
    }

    public void applyHeader(Long partyId, Long billingAddressId, Long warehouseId, LocalDate issueDate,
                            LocalDate dueDate, String currencyCode, BigDecimal exchangeRate,
                            InvoiceProfile requestedProfile, String notes) {
        this.partyId = partyId;
        this.billingAddressId = billingAddressId;
        this.warehouseId = warehouseId;
        this.issueDate = issueDate;
        this.dueDate = dueDate;
        this.currencyCode = currencyCode;
        this.exchangeRate = exchangeRate;
        this.profile = requestedProfile;
        this.notes = notes;
    }

    public void setInvoiceType(InvoiceType invoiceType) {
        this.invoiceType = invoiceType;
    }

    public void setInboxDocumentId(Long inboxDocumentId) {
        this.inboxDocumentId = inboxDocumentId;
    }

    /** Alış faturası (gelen kutusundan) doğrudan kayıtlı durumda oluşur; numara ve ETTN tedarikçinindir. */
    public void registerPurchase(String supplierInvoiceNo, UUID supplierEttn, DocumentKind kind, Long userId) {
        this.invoiceNo = supplierInvoiceNo;
        this.ettn = supplierEttn;
        this.documentKind = kind;
        this.approvedAt = Instant.now();
        this.approvedBy = userId;
        changeStatus(InvoiceStatus.REGISTERED, userId);
    }

    public void setOriginalInvoiceId(Long originalInvoiceId) {
        this.originalInvoiceId = originalInvoiceId;
    }

    public void replaceLines(List<InvoiceLine> newLines) {
        lines.clear();
        short no = 1;
        for (InvoiceLine line : newLines) {
            line.attachTo(this, no++);
            lines.add(line);
        }
    }

    public void setTotals(BigDecimal lineExtension, BigDecimal discount, BigDecimal taxExclusive, BigDecimal vat,
                          BigDecimal withholding, BigDecimal payable) {
        this.lineExtensionAmount = lineExtension;
        this.discountTotal = discount;
        this.taxExclusiveAmount = taxExclusive;
        this.vatTotal = vat;
        this.withholdingTotal = withholding;
        this.payableAmount = payable;
    }

    /** Onay: belge türü, senaryo, numara, ETTN ve düzenleyen şirketin bilgisi kesinleşir. */
    public void approve(DocumentKind kind, InvoiceProfile profile, Long seriesId, String invoiceNo, UUID ettn,
                        LocalTime issueTime, Long companyId, Long userId) {
        this.documentKind = kind;
        this.profile = profile;
        this.seriesId = seriesId;
        this.invoiceNo = invoiceNo;
        this.ettn = ettn;
        this.issueTime = issueTime;
        this.companyId = companyId;
        this.approvedAt = Instant.now();
        this.approvedBy = userId;
        changeStatus(InvoiceStatus.APPROVED, userId);
    }

    public void changeStatus(InvoiceStatus status, Long userId) {
        this.status = status;
        this.updatedAt = Instant.now();
        this.updatedBy = userId;
    }

    /** note null ise itiraz kaldırılır. */
    public void markDisputed(String note, Long userId) {
        this.disputedAt = note == null ? null : Instant.now();
        this.disputeNote = note;
        touch(userId);
    }

    public void touch(Long userId) {
        this.updatedAt = Instant.now();
        this.updatedBy = userId;
    }

    public Long getId() { return id; }
    public InvoiceDirection getDirection() { return direction; }
    public String getInvoiceNo() { return invoiceNo; }
    public UUID getEttn() { return ettn; }
    public Long getSeriesId() { return seriesId; }
    public DocumentKind getDocumentKind() { return documentKind; }
    public InvoiceProfile getProfile() { return profile; }
    public InvoiceType getInvoiceType() { return invoiceType; }
    public Long getCompanyId() { return companyId; }
    public Long getPartyId() { return partyId; }
    public Long getBillingAddressId() { return billingAddressId; }
    public Long getWarehouseId() { return warehouseId; }
    public LocalDate getIssueDate() { return issueDate; }
    public LocalTime getIssueTime() { return issueTime; }
    public LocalDate getDueDate() { return dueDate; }
    public String getCurrencyCode() { return currencyCode; }
    public BigDecimal getExchangeRate() { return exchangeRate; }
    public BigDecimal getLineExtensionAmount() { return lineExtensionAmount; }
    public BigDecimal getDiscountTotal() { return discountTotal; }
    public BigDecimal getTaxExclusiveAmount() { return taxExclusiveAmount; }
    public BigDecimal getVatTotal() { return vatTotal; }
    public BigDecimal getWithholdingTotal() { return withholdingTotal; }
    public BigDecimal getPayableAmount() { return payableAmount; }
    public InvoiceStatus getStatus() { return status; }
    public Long getOriginalInvoiceId() { return originalInvoiceId; }
    public Long getInboxDocumentId() { return inboxDocumentId; }
    public String getNotes() { return notes; }
    public Instant getApprovedAt() { return approvedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Long getCreatedBy() { return createdBy; }
    public Long getUpdatedBy() { return updatedBy; }
    public Instant getDisputedAt() { return disputedAt; }
    public String getDisputeNote() { return disputeNote; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Integer getVersion() { return version; }
    public List<InvoiceLine> getLines() { return lines; }
    public Set<Long> getDespatchIds() { return despatchIds; }

    /** İrsaliye satırı başına faturalanan miktar. sign: onayda +1, ters kayıtta -1. */
    public Map<Long, BigDecimal> despatchDeltas(BigDecimal sign) {
        Map<Long, BigDecimal> deltas = new LinkedHashMap<>();
        lines.stream().filter(l -> l.getDespatchLineId() != null)
                .forEach(l -> deltas.merge(l.getDespatchLineId(), l.getQuantity().multiply(sign), BigDecimal::add));
        return deltas;
    }
}
