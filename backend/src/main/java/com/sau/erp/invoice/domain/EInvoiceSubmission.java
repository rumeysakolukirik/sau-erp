package com.sau.erp.invoice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Entegratöre her gönderim denemesi ve yanıtı (FKS-05, FKS-07). Tablo: einvoice_submission */
@Entity
@Table(name = "einvoice_submission")
public class EInvoiceSubmission {

    /** PENDING: gönderildi, yanıt gelmedi; belgenin ulaşıp ulaşmadığı bilinmiyor (ENT-02). */
    public enum Status { PENDING, SUCCESS, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "invoice_id", nullable = false)
    private Long invoiceId;

    @Column(name = "attempt_no", nullable = false)
    private Short attemptNo;

    @Column(nullable = false, length = 50)
    private String integrator;

    @Column(name = "envelope_id")
    private UUID envelopeId;

    @Column(name = "request_xml", nullable = false, columnDefinition = "text")
    private String requestXml;

    @Column(name = "response_code", length = 20)
    private String responseCode;

    @Column(name = "response_message", length = 1000)
    private String responseMessage;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status = Status.PENDING;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    @Column(name = "responded_at")
    private Instant respondedAt;

    @Column(name = "checked_at")
    private Instant checkedAt;

    @Column(name = "trace_id", length = 32)
    private String traceId;

    protected EInvoiceSubmission() {
    }

    public EInvoiceSubmission(Long invoiceId, int attemptNo, String integrator, String requestXml, String traceId) {
        this.invoiceId = invoiceId;
        this.attemptNo = (short) attemptNo;
        this.integrator = integrator;
        this.requestXml = requestXml;
        this.traceId = traceId;
        this.sentAt = Instant.now();
    }

    public void complete(boolean success, UUID envelopeId, String code, String message) {
        this.status = success ? Status.SUCCESS : Status.FAILED;
        this.envelopeId = envelopeId;
        this.responseCode = code;
        this.responseMessage = message == null || message.length() <= 1000 ? message : message.substring(0, 1000);
        this.respondedAt = Instant.now();
    }

    /** Durum entegratörden soruldu. */
    public void checked() {
        this.checkedAt = Instant.now();
    }

    public Long getId() { return id; }
    public int getAttemptNo() { return attemptNo; }
    public String getIntegrator() { return integrator; }
    public UUID getEnvelopeId() { return envelopeId; }
    public String getRequestXml() { return requestXml; }
    public String getResponseCode() { return responseCode; }
    public String getResponseMessage() { return responseMessage; }
    public Status getStatus() { return status; }
    public Instant getSentAt() { return sentAt; }
    public Instant getRespondedAt() { return respondedAt; }
    public Instant getCheckedAt() { return checkedAt; }
}
