package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.ExpiryKind;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Bir depoda duran parti. daysLeft eksiyse tarih geçmiştir. */
public record LotStockDto(Long lotId, String lotNo, LocalDate expiryDate, ExpiryKind expiryKind, long daysLeft,
                          String status, String saleNote, Long productId, String productCode, String productName,
                          String unitCode, Long warehouseId, String warehouseCode, String warehouseName,
                          BigDecimal quantity) {
}
