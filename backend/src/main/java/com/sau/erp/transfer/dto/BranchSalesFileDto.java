package com.sau.erp.transfer.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** İşlenmiş gün sonu dosyası. */
public record BranchSalesFileDto(Long id, String fileName, Instant uploadedAt, String uploadedByName, int rowCount,
                                 LocalDate firstDay, LocalDate lastDay, String branches, BigDecimal quantity,
                                 BigDecimal amountTry) {
}
