/**
 * Elle yazılan tutarı okur: "1.234,56", "1234,56", "95.5", "1.500" (kuruş iki haneyi geçmediği için bin beş yüz).
 * Boş, sıfır, eksi veya okunamayan yazımda null döner; başka bir tutara çevrilip yanlış kaydedilmesin.
 */
export function parseMoney(text) {
  const t = String(text ?? '').replace(/\s/g, '');
  let value = null;
  if (/^\d{1,3}(\.\d{3})+(,\d{1,2})?$/.test(t)) value = Number(t.replace(/\./g, '').replace(',', '.'));
  else if (/^\d+([.,]\d{1,2})?$/.test(t)) value = Number(t.replace(',', '.'));
  return value > 0 ? value : null;
}
