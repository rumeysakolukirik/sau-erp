package com.sau.erp.report.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** e-Fatura / e-Arşiv gönderim durumu (RAP-10): belge türü × durum sayıları ve dikkat isteyen faturalar. */
public record EInvoiceStatusDto(List<Count> counts, List<Attention> attention) {

    public record Count(String documentKind, String status, long count, BigDecimal total) {
    }

    public record Attention(Long invoiceId, String invoiceNo, String partyName, String status, String profile,
                            LocalDate issueDate, String reason) {
    }
}
