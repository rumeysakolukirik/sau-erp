package com.sau.erp.invoice.dto;

import com.sau.erp.invoice.domain.DocumentKind;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.invoice.domain.InvoiceStatus;
import com.sau.erp.invoice.domain.InvoiceType;

import java.math.BigDecimal;
import java.time.LocalDate;

public record InvoiceSummaryDto(Long id, String invoiceNo, InvoiceType invoiceType, DocumentKind documentKind,
                                InvoiceProfile profile, InvoiceStatus status, LocalDate issueDate, LocalDate dueDate,
                                Long partyId, String partyCode, String partyName, String currencyCode,
                                BigDecimal payableAmount) {
}
