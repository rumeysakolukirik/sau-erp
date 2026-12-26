/**
 * Fatura tipi veya KDV oranı değişince gizlenen vergi alanlarını boşaltır. Kalemde eski değer durur (tip geri
 * alınırsa kaybolmasın), ama ekranda görünmeyen değer ne önizlemeye girer ne de sunucuya gider.
 */
export function visibleTaxFields(line, invoiceType) {
  const withholding = invoiceType === 'TEVKIFAT';
  const exemption = invoiceType === 'ISTISNA' || Number(line.vatRate) === 0;
  return {
    ...line,
    withholdingCode: withholding ? line.withholdingCode : '',
    withholdingRate: withholding ? line.withholdingRate : '',
    exemptionCode: exemption ? line.exemptionCode : '',
  };
}
