// Türkçe biçimlendirme (Hermes Intl desteğine bağımlı olmadan, elle).

export function formatMoney(value, currency) {
  if (value === null || value === undefined || value === '') return '—';
  const n = Number(value);
  const fixed = Math.abs(n).toFixed(2);
  const [int, dec] = fixed.split('.');
  const grouped = int.replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return `${n < 0 ? '-' : ''}${grouped},${dec}${currency ? ` ${currency}` : ''}`;
}

export function formatQty(value) {
  if (value === null || value === undefined) return '—';
  const n = Number(value);
  return Number.isInteger(n) ? String(n).replace(/\B(?=(\d{3})+(?!\d))/g, '.') : String(n).replace('.', ',');
}

export function formatDate(iso) {
  if (!iso) return '—';
  const [y, m, d] = String(iso).slice(0, 10).split('-');
  return `${d}.${m}.${y}`;
}

/** Telefonun saat dilimindeki gün (YYYY-AA-GG). toISOString UTC verdiği için gece dünün tarihini yazardı. */
export function localIsoDate(d = new Date()) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export const INVOICE_STATUSES = {
  DRAFT: 'Taslak', APPROVED: 'Onaylandı', SENT: 'Gönderildi', DELIVERED: 'Alıcıya ulaştı',
  ACCEPTED: 'Kabul edildi', REJECTED: 'Reddedildi', CANCELLED: 'İptal', ERROR: 'Gönderim hatası', REGISTERED: 'Kayıtlı',
};
export const INBOX_STATUSES = {
  NEW: 'Yeni', IN_REVIEW: 'İncelemede', PENDING_APPROVAL: 'Yönetici onayında', ACCEPTED: 'Kabul edildi',
  REJECTED: 'Reddedildi', REGISTERED: 'Kayda alındı',
};
export const DOCUMENT_KINDS = { E_INVOICE: 'e-Fatura', E_ARCHIVE: 'e-Arşiv', PAPER: 'Kâğıt' };
export const CHECK_NAMES = {
  PARTY_MATCH: 'Cari eşleşmesi', DUPLICATE: 'Mükerrer', TOTALS: 'Toplamlar', VAT_CALC: 'KDV hesabı',
  DESPATCH_MATCH: 'İrsaliye', PRODUCT_MATCH: 'Ürün eşleşmesi', DEADLINE: 'Yanıt süresi',
};
