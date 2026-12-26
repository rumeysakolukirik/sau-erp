package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.ExpiryKind;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.domain.ProductType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ProductDetailDto(Long id, String code, String name, ProductType productType,
                               Long unitId, String unitCode, String unitName,
                               Long vatRateId, BigDecimal vatRate, String barcode,
                               BigDecimal purchasePrice, BigDecimal salesPrice, String currencyCode,
                               boolean trackStock, BigDecimal minStock, ExpiryKind expiryKind,
                               Integer expiryWarnDays, boolean active, Integer version,
                               BigDecimal totalQuantity, boolean belowMinimum, List<StockBalanceDto> stock,
                               Instant createdAt, Instant updatedAt) {

    public static ProductDetailDto from(Product p, List<StockBalanceDto> stock) {
        BigDecimal total = stock.stream().map(StockBalanceDto::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean below = p.isTrackStock() && p.getMinStock() != null && total.compareTo(p.getMinStock()) < 0;
        return new ProductDetailDto(p.getId(), p.getCode(), p.getName(), p.getProductType(),
                p.getUnit().getId(), p.getUnit().getCode(), p.getUnit().getName(),
                p.getVatRate().getId(), p.getVatRate().getRate(), p.getBarcode(),
                p.getPurchasePrice(), p.getSalesPrice(), p.getCurrencyCode(),
                p.isTrackStock(), p.getMinStock(), p.getExpiryKind(), p.getExpiryWarnDays(), p.isActive(), p.getVersion(),
                total, below, stock, p.getCreatedAt(), p.getUpdatedAt());
    }

    /** MAL-03: satış rolü maliyeti göremez; alan yanıta hiç yazılmaz. */
    public ProductDetailDto withoutPurchasePrice() {
        return new ProductDetailDto(id, code, name, productType, unitId, unitCode, unitName, vatRateId, vatRate, barcode,
                null, salesPrice, currencyCode, trackStock, minStock, expiryKind, expiryWarnDays, active, version,
                totalQuantity, belowMinimum, stock, createdAt, updatedAt);
    }
}
