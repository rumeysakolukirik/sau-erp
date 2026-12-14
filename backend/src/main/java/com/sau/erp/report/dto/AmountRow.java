package com.sau.erp.report.dto;

import java.math.BigDecimal;

/** Gruplu tutar satırı (TL): satış/alış raporları. İadeler eksi yönde dahildir. */
public record AmountRow(String key, String label, long invoiceCount, BigDecimal netAmount, BigDecimal vatAmount,
                        BigDecimal withholdingAmount, BigDecimal totalAmount) {
}
