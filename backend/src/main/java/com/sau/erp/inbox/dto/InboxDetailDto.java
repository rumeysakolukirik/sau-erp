package com.sau.erp.inbox.dto;

import com.sau.erp.common.workflow.ProcessStepDto;
import com.sau.erp.inbox.domain.CheckCode;
import com.sau.erp.inbox.domain.CheckOutcome;
import com.sau.erp.inbox.domain.InboxResponseStatus;
import com.sau.erp.inbox.domain.InboxSource;
import com.sau.erp.inbox.domain.InboxStatus;
import com.sau.erp.inbox.domain.ObjectionMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record InboxDetailDto(
        Long id, InboxSource source, InboxStatus status, Instant receivedAt,
        String senderTaxId, String senderTitle, Long partyId, String partyCode, String partyName,
        String invoiceNo, UUID ettn, String profile, String invoiceType, LocalDate issueDate, LocalDate dueDate,
        String currencyCode, BigDecimal exchangeRate, BigDecimal taxExclusiveAmount, BigDecimal vatTotal,
        BigDecimal payableAmount, boolean hasXml, Long attachmentId, String attachmentName,
        LocalDate responseDeadline, Long daysLeft, Instant responseSentAt, String rejectReason,
        ObjectionMethod objectionMethod, String objectionReference, LocalDate objectionDate,
        Long assignedTo, String assignedToName, boolean approvalRequired, BigDecimal approvalLimit,
        Instant approvalRequestedAt, Instant decidedAt, String decidedByName,
        Long purchaseInvoiceId, String purchaseInvoiceNo, Integer version,
        List<Line> lines, List<Check> checks, List<ProcessStepDto> steps,
        Response response) {

    public record Line(Long id, int lineNo, String description, String sellerItemCode, BigDecimal quantity,
                       String unitCode, BigDecimal unitPrice, BigDecimal lineAmount, BigDecimal vatRate,
                       BigDecimal vatAmount, Long matchedProductId, String matchedProductCode, boolean tracksExpiry) {
    }

    /** Ticari faturaya verilen yanıtın gönderimi; yanıt gerekmeyen belgede yoktur. */
    public record Response(InboxResponseStatus status, boolean accepted, int attempts, String message, Instant sentAt) {
    }

    public record Check(CheckCode code, CheckOutcome result, String message) {
    }
}
