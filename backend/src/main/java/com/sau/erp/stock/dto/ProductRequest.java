package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.ExpiryKind;
import com.sau.erp.stock.domain.ProductType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Ürün/hizmet kartı. Güncellemede version zorunludur. */
public record ProductRequest(
        @NotBlank @Size(max = 50) @Pattern(regexp = "[A-Za-z0-9._-]+", message = "Kod yalnızca harf, rakam, . _ - içerebilir")
        String code,
        @NotBlank @Size(max = 250) String name,
        @NotNull ProductType productType,
        @NotNull Long unitId,
        @NotNull Long vatRateId,
        @Size(max = 50) String barcode,
        @DecimalMin("0") @Digits(integer = 14, fraction = 4) BigDecimal purchasePrice,
        @DecimalMin("0") @Digits(integer = 14, fraction = 4) BigDecimal salesPrice,
        @Pattern(regexp = "[A-Z]{3}") String currencyCode,
        Boolean trackStock,
        @DecimalMin("0") @Digits(integer = 14, fraction = 4) BigDecimal minStock,
        ExpiryKind expiryKind,
        @Min(0) @Max(365) Integer expiryWarnDays,
        Integer version) {
}
