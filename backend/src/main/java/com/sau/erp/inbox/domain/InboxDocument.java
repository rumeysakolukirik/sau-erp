package com.sau.erp.inbox.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Gelen kutusundaki fatura belgesi. Tablo: inbox_document */
@Entity
@Table(name = "inbox_document")
public class InboxDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private InboxSource source;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "sender_tax_id", length = 11)
    private String senderTaxId;

    @Column(name = "sender_title", length = 250)
    private String senderTitle;

    @Column(name = "party_id")
    private Long partyId;

    @Column(name = "invoice_no", length = 30)
    private String invoiceNo;

    @Column
    private UUID ettn;

    @Column(length = 20)
    private String profile;

    @Column(name = "invoice_type", length = 20)
    private String invoiceType;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", length = 3)
    private String currencyCode;

    @Column(name = "exchange_rate", precision = 18, scale = 6)
    private BigDecimal exchangeRate;

    @Column(name = "tax_exclusive_amount", precision = 18, scale = 2)
    private BigDecimal taxExclusiveAmount;

    @Column(name = "vat_total", precision = 18, scale = 2)
    private BigDecimal vatTotal;

    @Column(name = "payable_amount", precision = 18, scale = 2)
    private BigDecimal payableAmount;

    @Column(name = "raw_xml", columnDefinition = "text")
    private String rawXml;

    @Column(name = "attachment_id")
    private Long attachmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InboxStatus status = InboxStatus.NEW;

    @Column(name = "response_deadline")
    private LocalDate responseDeadline;

    @Column(name = "response_sent_at")
    private Instant responseSentAt;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "objection_method", length = 20)
    private ObjectionMethod objectionMethod;

    @Column(name = "objection_reference", length = 100)
    private String objectionReference;

    @Column(name = "objection_date")
    private LocalDate objectionDate;

    @Column(name = "assigned_to")
    private Long assignedTo;

    @Column(name = "process_instance_id", length = 36)
    private String processInstanceId;

    @Column(name = "purchase_invoice_id")
    private Long purchaseInvoiceId;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "approval_requested_by")
    private Long approvalRequestedBy;

    @Column(name = "approval_requested_at")
    private Instant approvalRequestedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Integer version;

    @OneToMany(mappedBy = "document", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo ASC")
    private List<InboxDocumentLine> lines = new ArrayList<>();

    @OneToMany(mappedBy = "document", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<InboxCheckResult> checks = new ArrayList<>();

    protected InboxDocument() {
    }

    public InboxDocument(InboxSource source) {
        this.source = source;
        this.receivedAt = Instant.now();
        this.createdAt = this.receivedAt;
        this.updatedAt = this.receivedAt;
    }

    public void applyHeader(String senderTaxId, String senderTitle, String invoiceNo, UUID ettn, String profile,
                            String invoiceType, LocalDate issueDate, LocalDate dueDate, String currencyCode,
                            BigDecimal exchangeRate, BigDecimal taxExclusiveAmount, BigDecimal vatTotal,
                            BigDecimal payableAmount) {
        this.senderTaxId = senderTaxId;
        this.senderTitle = senderTitle;
        this.invoiceNo = invoiceNo;
        this.ettn = ettn;
        this.profile = profile;
        this.invoiceType = invoiceType;
        this.issueDate = issueDate;
        this.dueDate = dueDate;
        this.currencyCode = currencyCode;
        this.exchangeRate = exchangeRate;
        this.taxExclusiveAmount = taxExclusiveAmount;
        this.vatTotal = vatTotal;
        this.payableAmount = payableAmount;
        touch();
    }

    public void replaceLines(List<InboxDocumentLine> newLines) {
        lines.clear();
        short no = 1;
        for (InboxDocumentLine l : newLines) {
            l.attachTo(this, no++);
            lines.add(l);
        }
    }

    public void replaceChecks(List<InboxCheckResult> results) {
        checks.clear();
        results.forEach(r -> {
            r.attachTo(this);
            checks.add(r);
        });
    }

    public boolean hasFailedChecks() {
        return checks.stream().anyMatch(c -> c.getResult() == CheckOutcome.FAIL);
    }

    public boolean isCommercial() {
        return "TICARIFATURA".equals(profile);
    }

    /** E-postayla gelen e-Faturanın aslı entegratörden ulaştı: belge artık resmî e-Faturadır. */
    public void becomeEInvoice(String officialXml) {
        this.source = InboxSource.E_INVOICE;
        this.rawXml = officialXml;
        touch();
    }

    public void setRawXml(String rawXml) { this.rawXml = rawXml; }
    public void setAttachmentId(Long attachmentId) { this.attachmentId = attachmentId; }
    public void setPartyId(Long partyId) { this.partyId = partyId; touch(); }
    public void setResponseDeadline(LocalDate deadline) { this.responseDeadline = deadline; }
    public void setProcessInstanceId(String id) { this.processInstanceId = id; }
    public void assignTo(Long userId) { this.assignedTo = userId; touch(); }

    public void changeStatus(InboxStatus status) {
        this.status = status;
        touch();
    }

    public void requestApproval(Long userId) {
        this.approvalRequestedBy = userId;
        this.approvalRequestedAt = Instant.now();
        changeStatus(InboxStatus.PENDING_APPROVAL);
    }

    public void decide(InboxStatus result, String rejectReason, Long userId) {
        this.rejectReason = rejectReason;
        this.decidedAt = Instant.now();
        this.decidedBy = userId;
        changeStatus(result);
    }

    /** Temel e-Fatura: ret, KEP/noter/taahhütlü mektupla yapılan itirazın bilgisiyle kaydedilir (BR-25). */
    public void recordObjection(ObjectionMethod method, String reference, LocalDate date) {
        this.objectionMethod = method;
        this.objectionReference = reference;
        this.objectionDate = date;
    }

    /** Temel e-Fatura: alıcı sistem üzerinden ret yanıtı veremez. */
    public boolean isBasicEInvoice() {
        return source == InboxSource.E_INVOICE && "TEMELFATURA".equals(profile);
    }

    public void markResponseSent() {
        this.responseSentAt = Instant.now();
    }

    public void register(Long purchaseInvoiceId) {
        this.purchaseInvoiceId = purchaseInvoiceId;
        changeStatus(InboxStatus.REGISTERED);
    }

    private void touch() {
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public InboxSource getSource() { return source; }
    public Instant getReceivedAt() { return receivedAt; }
    public String getSenderTaxId() { return senderTaxId; }
    public String getSenderTitle() { return senderTitle; }
    public Long getPartyId() { return partyId; }
    public String getInvoiceNo() { return invoiceNo; }
    public UUID getEttn() { return ettn; }
    public String getProfile() { return profile; }
    public String getInvoiceType() { return invoiceType; }
    public LocalDate getIssueDate() { return issueDate; }
    public LocalDate getDueDate() { return dueDate; }
    public String getCurrencyCode() { return currencyCode; }
    public BigDecimal getExchangeRate() { return exchangeRate; }
    public BigDecimal getTaxExclusiveAmount() { return taxExclusiveAmount; }
    public BigDecimal getVatTotal() { return vatTotal; }
    public BigDecimal getPayableAmount() { return payableAmount; }
    public String getRawXml() { return rawXml; }
    public Long getAttachmentId() { return attachmentId; }
    public InboxStatus getStatus() { return status; }
    public LocalDate getResponseDeadline() { return responseDeadline; }
    public Instant getResponseSentAt() { return responseSentAt; }
    public String getRejectReason() { return rejectReason; }
    public ObjectionMethod getObjectionMethod() { return objectionMethod; }
    public String getObjectionReference() { return objectionReference; }
    public LocalDate getObjectionDate() { return objectionDate; }
    public Long getAssignedTo() { return assignedTo; }
    public String getProcessInstanceId() { return processInstanceId; }
    public Long getPurchaseInvoiceId() { return purchaseInvoiceId; }
    public Instant getDecidedAt() { return decidedAt; }
    public Long getDecidedBy() { return decidedBy; }
    public Long getApprovalRequestedBy() { return approvalRequestedBy; }
    public Instant getApprovalRequestedAt() { return approvalRequestedAt; }
    public Integer getVersion() { return version; }
    public List<InboxDocumentLine> getLines() { return lines; }
    public List<InboxCheckResult> getChecks() { return checks; }
}
