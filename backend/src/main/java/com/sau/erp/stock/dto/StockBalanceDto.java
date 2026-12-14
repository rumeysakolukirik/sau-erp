package com.sau.erp.stock.dto;

import java.math.BigDecimal;

/** Ürün + depo bazında anlık stok (STK-07). */
public record StockBalanceDto(Long productId, String productCode, String productName, String unitCode,
                              Long warehouseId, String warehouseCode, String warehouseName,
                              BigDecimal quantity, BigDecimal minStock) {
}
