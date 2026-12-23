package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.ExpiryKind;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.domain.ProductType;

import java.math.BigDecimal;

public record ProductSummaryDto(Long id, String code, String name, ProductType productType, Long unitId, BigDecimal vatRate,
                                String unitCode, String barcode, BigDecimal salesPrice, String currencyCode,
                                boolean trackStock, ExpiryKind expiryKind, boolean active) {

    public static ProductSummaryDto from(Product p) {
        return new ProductSummaryDto(p.getId(), p.getCode(), p.getName(), p.getProductType(), p.getUnit().getId(), p.getVatRate().getRate(),
                p.getUnit().getCode(), p.getBarcode(), p.getSalesPrice(), p.getCurrencyCode(), p.isTrackStock(), p.getExpiryKind(),
                p.isActive());
    }
}
