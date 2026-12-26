import { MOVEMENT_TYPES, TXN_SOURCES } from '../../utils/format.js';

/** Belge türü: [adı, ekranının adresi]. Çekin ayrı sayfası olmadığı için listesine gidilir. */
const DOCUMENTS = {
  INVOICE: ['Satış faturası', (id) => `/faturalar/${id}`],
  INBOX: ['Gelen fatura', (id) => `/gelen-kutusu/${id}`],
  PAYMENT: ['Fiş', (id) => `/finans/fisler/${id}`],
  CHEQUE: ['Çek/senet', () => '/finans/cekler'],
  DESPATCH: ['İrsaliye', (id) => `/irsaliyeler/${id}`],
  TRANSFER: ['Transfer', (id) => `/stok/transferler/${id}`],
};

/** Hareketin belgesi: {label, to}. Yetki yoksa `to` olmaz; belgesiz harekette null döner. */
export function documentLink(doc) {
  if (!doc) return null;
  const [name, path] = DOCUMENTS[doc.type];
  if (doc.restricted) return { label: `${name} (görme yetkiniz yok)` };
  return { label: `${name} ${doc.number ?? ''}`.trim(), to: path(doc.id) };
}

export const lineType = (kind, type) => (kind === 'PARTY_BALANCE' ? TXN_SOURCES : MOVEMENT_TYPES)[type] ?? type;

/** Rakamın bir cümlelik açıklaması. */
export function explanation(trace) {
  const count = trace.lines.length + trace.earlierCount;
  if (count === 0) return 'Bu rakamı oluşturan hareket yok.';
  return {
    PARTY_BALANCE: `Bu bakiye ${count} hareketin toplamı. Artı tutar carinin borcunu artırır, eksi tutar azaltır.`,
    STOCK: `Bu miktar ${count} stok hareketinin toplamı. Girişler artı, çıkışlar eksidir.`,
    COST: `Ortalama maliyet ${count} hareket sırayla işlenerek hesaplandı. Yalnızca girişler ortalamayı değiştirir. Depolar arası transfer ve iptal edilen hareketler listede yoktur.`,
    MARGIN: `Bu kâr ${count} satış satırının toplamı. Her satırda kâr, satış tutarından malın o günkü maliyeti çıkarılarak bulunur.`,
  }[trace.kind];
}
