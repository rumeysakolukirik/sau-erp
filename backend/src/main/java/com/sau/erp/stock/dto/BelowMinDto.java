package com.sau.erp.stock.dto;

import java.math.BigDecimal;

/** Minimum stok altındaki ürün: tüm depolardaki toplam miktar ile. */
public record BelowMinDto(Long productId, String productCode, String productName, String unitCode,
                          BigDecimal minStock, BigDecimal totalQuantity) {
}
