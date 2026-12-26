/**
 * Elle yazılan tutarı okur: "1.234,56", "1234,56", "1.500" (kuruş iki haneyi geçmediği için bin beş yüz), "95.5".
 * Boş veya okunamayan yazımda null döner; 0 veya NaN'e çevrilip yanlış kaydedilmesin.
 */
export function parseMoney(text) {
  const t = String(text ?? '').replace(/\s/g, '');
  if (/^-?\d{1,3}(\.\d{3})+(,\d{1,2})?$/.test(t)) return Number(t.replaceAll('.', '').replace(',', '.'));
  if (/^-?\d+([.,]\d{1,2})?$/.test(t)) return Number(t.replace(',', '.'));
  return null;
}

/** Tutarları para birimine göre ayrı toplar: [['TRY', 1250], ['USD', 500.25]]. */
export function totalsByCurrency(items) {
  const totals = new Map();
  for (const i of items) totals.set(i.currencyCode, (totals.get(i.currencyCode) ?? 0) + Number(i.amount));
  return [...totals];
}
