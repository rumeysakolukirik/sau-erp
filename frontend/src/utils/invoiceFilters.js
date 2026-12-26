import { localIsoDate } from './returnDraft.js';

/** Satış faturası listesi filtrelerinin boş hali. */
export const EMPTY_INVOICE_FILTERS = { q: '', status: '', from: '', to: '' };

/** Başlangıç bitişten sonraysa kullanıcıya gösterilecek mesaj, aksi halde null (backend de 400 döner). */
export function dateRangeError(from, to) {
  if (from && to && from > to) return 'Başlangıç tarihi bitiş tarihinden sonra olamaz';
  return null;
}

/** API sorgu parametreleri: boş filtreler gönderilmez. */
export function invoiceListParams(query, page, size = 20) {
  const params = { page, size };
  const q = query.q?.trim();
  if (q) params.q = q;
  if (query.status) params.status = query.status;
  if (query.from) params.from = query.from;
  if (query.to) params.to = query.to;
  return params;
}

/** Hazır aralıklar (kullanıcının yerel tarihine göre): bu ay, geçen ay, bu yıl. */
export function presetRange(preset, today = new Date()) {
  const y = today.getFullYear();
  const m = today.getMonth();
  switch (preset) {
    case 'thisMonth':
      return { from: localIsoDate(new Date(y, m, 1)), to: localIsoDate(new Date(y, m + 1, 0)) };
    case 'lastMonth':
      return { from: localIsoDate(new Date(y, m - 1, 1)), to: localIsoDate(new Date(y, m, 0)) };
    case 'thisYear':
      return { from: `${y}-01-01`, to: `${y}-12-31` };
    default:
      return { from: '', to: '' };
  }
}
