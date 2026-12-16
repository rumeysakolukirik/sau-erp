// İade faturası formu (FKS-09) için saf mantık: miktar doğrulaması, istek gövdesi ve canlı tutar önizlemesi.
// Kesin kontrol backend'dedir (önceki iadeler dahil); burada kullanıcı göndermeden önce bariz hataları görür.
import { calculateTotals } from './invoiceMath.js';

const EPS = 1e-9;

/** Kullanıcının yerel saatine göre YYYY-AA-GG (toISOString UTC'ye çevirdiği için gece 00-03 arası bir gün geri kalır). */
export function localIsoDate(date = new Date()) {
  const p = (v) => String(v).padStart(2, '0');
  return `${date.getFullYear()}-${p(date.getMonth() + 1)}-${p(date.getDate())}`;
}

/** Her satır için faturadaki miktarın tamamı (Tümünü iade et). */
export function fullReturnQuantities(invoiceLines) {
  return Object.fromEntries(invoiceLines.map((l) => [l.id, String(l.quantity)]));
}

/**
 * Girilen miktarları doğrular.
 * @returns {{ lines: {originalLineId:number, quantity:number}[], errors: Record<number,string>, empty: boolean }}
 */
export function buildReturnLines(invoiceLines, quantities) {
  const lines = [];
  const errors = {};
  for (const l of invoiceLines) {
    const raw = quantities[l.id];
    if (raw === undefined || raw === null || String(raw).trim() === '') continue;
    const q = Number(String(raw).replace(',', '.'));
    if (!Number.isFinite(q) || q < 0) {
      errors[l.id] = 'Geçerli bir miktar giriniz';
    } else if (q > Number(l.quantity) + EPS) {
      errors[l.id] = `Faturadaki miktardan (${l.quantity}) fazla iade edilemez`;
    } else if (q > 0) {
      lines.push({ originalLineId: l.id, quantity: q });
    }
  }
  return { lines, errors, empty: lines.length === 0 };
}

/** İade taslağının tahmini tutarları: fiyat, iskonto, KDV ve tevkifat orijinal satırdan. */
export function returnPreview(invoiceLines, quantities) {
  const { lines } = buildReturnLines(invoiceLines, quantities);
  const byId = new Map(invoiceLines.map((l) => [l.id, l]));
  return calculateTotals(
    lines.map((r) => {
      const o = byId.get(r.originalLineId);
      return {
        quantity: r.quantity,
        unitPrice: o.unitPrice,
        discountRate: o.discountRate,
        vatRate: o.vatRate,
        withholdingRate: o.withholdingRate,
      };
    }),
  );
}
