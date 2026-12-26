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

/**
 * Ticari faturaya verilen kabul/ret yanıtının gönderim durumu (ENT-03). Yanıt gerekmediyse null.
 * Yanıt kuyruğundan önceki belgelerde yalnızca responseSentAt vardır.
 */
export function responseState({ response, responseSentAt }) {
  if (!response) {
    return responseSentAt ? { label: 'Yanıt', text: 'İletildi', tone: 'good', sentAt: responseSentAt } : null;
  }
  const label = response.accepted ? 'Kabul yanıtı' : 'Ret yanıtı';
  if (response.status === 'SENT') {
    return { label, text: 'İletildi', tone: 'good', sentAt: response.sentAt };
  }
  if (response.status === 'FAILED') {
    return {
      label, text: 'İletilemedi', tone: 'bad',
      detail: `Kararınız kayıtlı, ama yanıt karşı tarafa iletilemedi: ${response.message}`,
    };
  }
  return {
    label, text: 'İletiliyor', tone: 'warn',
    detail: response.message
      ? `Kararınız kayıtlı. Yanıt henüz iletilemedi, program kendiliğinden yeniden deneyecek: ${response.message}`
      : 'Kararınız kayıtlı. Yanıt karşı tarafa iletiliyor.',
  };
}
