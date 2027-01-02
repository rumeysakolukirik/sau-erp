package com.sau.erp.invoice.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Fatura satırı. Ürün seçilirse birim, açıklama, birim fiyat ve KDV oranı boş bırakılabilir (karttan gelir).
 * Karttaki fiyat başka para birimindeyse fatura tarihindeki kurla çevrilir. Hane sınırları veritabanı sütunlarıyla
 * aynıdır: fazlası kabul edilseydi tutar, kaydedilenden farklı bir oranla hesaplanırdı.
 * Ürünsüz (serbest) satırda birim, açıklama, fiyat ve KDV zorunludur.
 */
public record InvoiceLineRequest(
        Long productId,
        @Size(max = 500) String description,
        @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity,
        Long unitId,
        @DecimalMin("0") @Digits(integer = 14, fraction = 4) BigDecimal unitPrice,
        @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal discountRate,
        @DecimalMin("0") @DecimalMax("100") BigDecimal vatRate,
        @Size(max = 10) String withholdingCode,
        @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal withholdingRate,
        @Size(max = 10) String exemptionCode,
        Long despatchLineId) {
}
