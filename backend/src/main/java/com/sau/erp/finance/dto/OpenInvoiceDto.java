package com.sau.erp.finance.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Kapanmamış fatura (FIN-05): ödenecek − kapanan = açık. overdueDays > 0 ise vadesi geçmiş. */
public record OpenInvoiceDto(Long invoiceId, String invoiceNo, String direction, String invoiceType,
                             LocalDate issueDate, LocalDate dueDate, String currencyCode, BigDecimal payableAmount,
                             BigDecimal allocatedAmount, BigDecimal openAmount, long overdueDays) {
}
