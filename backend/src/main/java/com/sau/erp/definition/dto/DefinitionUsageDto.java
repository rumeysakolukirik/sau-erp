package com.sau.erp.definition.dto;

/**
 * Tanımın nerede kullanıldığı.
 *
 * @param used               herhangi bir ürün veya belgede geçiyor; silinemez, kodu ve oranı değişmez
 * @param activeProductCount tanımı kullanan aktif ürün sayısı
 * @param draftInvoiceCount  tanımı satırında taşıyan taslak fatura sayısı
 */
public record DefinitionUsageDto(boolean used, long activeProductCount, long draftInvoiceCount) {
}
