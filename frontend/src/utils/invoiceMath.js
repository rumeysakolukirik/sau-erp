// Fatura tutar hesabı — backend'deki InvoiceCalculator (BR-07) ile aynı kurallar.
// Satır bazında 2 ondalık, yarım yukarı yuvarlama. Ekranda canlı önizleme içindir; kesin tutar backend'de hesaplanır.

// İkili sayı hatası (2,135 → 2,13499…) 15 anlamlı haneye indirilerek temizlenir; sonra yarım kuruş yukarı yuvarlanır
const round2 = (v) => Math.round(Number((v * 100).toPrecision(15))) / 100;
const n = (v) => (v === '' || v === null || v === undefined ? 0 : Number(v));

export function calculateLine(line) {
  const gross = round2(n(line.quantity) * n(line.unitPrice));
  const discount = round2((gross * n(line.discountRate)) / 100);
  const net = round2(gross - discount);
  const vat = round2((net * n(line.vatRate)) / 100);
  const withholding = line.withholdingRate ? round2((vat * n(line.withholdingRate)) / 100) : 0;
  return { gross, discount, net, vat, withholding };
}

export function calculateTotals(lines) {
  const t = { gross: 0, discount: 0, net: 0, vat: 0, withholding: 0 };
  for (const line of lines) {
    const c = calculateLine(line);
    for (const k of Object.keys(t)) t[k] = round2(t[k] + c[k]);
  }
  return { ...t, payable: round2(t.net + t.vat - t.withholding) };
}
