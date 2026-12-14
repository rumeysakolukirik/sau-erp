package com.sau.erp.report.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** KDV özeti (RAP-12): oran bazında hesaplanan (satış) ve indirilecek (alış) KDV; tevkifat ayrı. TL. */
public record VatSummaryDto(LocalDate from, LocalDate to, List<Rate> rates, BigDecimal salesVat, BigDecimal purchaseVat,
                            BigDecimal salesWithholding, BigDecimal purchaseWithholding, BigDecimal netVatPayable) {

    public record Rate(BigDecimal rate, BigDecimal salesBase, BigDecimal salesVat, BigDecimal purchaseBase,
                       BigDecimal purchaseVat) {
    }
}
