package com.sau.erp.stock.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Faturaya aktarılacak irsaliye satırı (kalan = irsaliye miktarı - faturalanan). */
public record DespatchLineForInvoice(Long despatchId, String despatchNo, LocalDate despatchDate, Long partyId,
                                     Long warehouseId, Long despatchLineId, Long productId, BigDecimal remaining) {
}
