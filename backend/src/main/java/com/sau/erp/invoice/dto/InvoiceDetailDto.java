package com.sau.erp.invoice.dto;

import com.sau.erp.invoice.domain.DocumentKind;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.invoice.domain.InvoiceStatus;
import com.sau.erp.invoice.domain.InvoiceType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public record InvoiceDetailDto(
        Long id, String invoiceNo, UUID ettn, InvoiceType invoiceType, DocumentKind documentKind,
        InvoiceProfile profile, InvoiceStatus status, LocalDate issueDate, LocalTime issueTime, LocalDate dueDate,
        Long partyId, String partyCode, String partyName, String partyTaxId, boolean partyEInvoiceRegistered,
        Long warehouseId, String warehouseCode, String currencyCode, BigDecimal exchangeRate,
        BigDecimal lineExtensionAmount, BigDecimal discountTotal, BigDecimal taxExclusiveAmount,
        BigDecimal vatTotal, BigDecimal withholdingTotal, BigDecimal payableAmount,
        Long originalInvoiceId, String originalInvoiceNo, Set<Long> despatchIds, String notes, Integer version,
        List<Line> lines, List<History> history, List<Submission> submissions,
        Instant approvedAt, Instant createdAt, Instant disputedAt, String disputeNote) {

    public record Line(Long id, int lineNo, Long productId, String productCode, String description,
                       BigDecimal quantity, Long unitId, String unitCode, BigDecimal unitPrice,
                       BigDecimal discountRate, BigDecimal discountAmount, BigDecimal lineAmount,
                       BigDecimal vatRate, BigDecimal vatAmount, String withholdingCode, BigDecimal withholdingRate,
                       BigDecimal withholdingAmount, String exemptionCode, Long despatchLineId, Long originalLineId) {
    }

    public record History(InvoiceStatus fromStatus, InvoiceStatus toStatus, String note, Instant changedAt) {
    }

    public record Submission(int attemptNo, String integrator, UUID envelopeId, String status, String responseCode,
                             String responseMessage, Instant sentAt, Instant respondedAt, Instant checkedAt) {
    }
}
