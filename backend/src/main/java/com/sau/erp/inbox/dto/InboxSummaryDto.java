package com.sau.erp.inbox.dto;

import com.sau.erp.inbox.domain.InboxSource;
import com.sau.erp.inbox.domain.InboxStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record InboxSummaryDto(Long id, InboxSource source, InboxStatus status, Instant receivedAt,
                              String senderTaxId, String senderTitle, Long partyId, String partyCode,
                              String invoiceNo, String profile, LocalDate issueDate, String currencyCode,
                              BigDecimal payableAmount, LocalDate responseDeadline, Long daysLeft,
                              int failedChecks, int warnings, Long assignedTo, String assignedToName) {
}
