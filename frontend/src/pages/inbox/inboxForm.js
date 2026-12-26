// Gelen fatura ekranlarının saf mantığı.

const numberOrNull = (v) => (v === '' || v === null || v === undefined ? null : Number(v));

/** Elle girilen kalemin istek gövdesi. Boş sayı null gider; sunucu "zorunlu" der, 0 TL olarak kaydetmez. */
export const manualLineBody = (l) => ({
  description: l.description,
  sellerItemCode: l.sellerItemCode || null,
  quantity: numberOrNull(l.quantity),
  unitPrice: numberOrNull(l.unitPrice),
  vatRate: Number(l.vatRate),
});

/** Yanıt süresinin yanındaki yazı. API, karara bağlanan belgede daysLeft alanını hiç göndermez. */
export function daysLeftText(daysLeft) {
  if (daysLeft === null || daysLeft === undefined) return '';
  return daysLeft < 0 ? ' (doldu)' : ` (${daysLeft} gün kaldı)`;
}
