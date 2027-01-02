// Liste ekranlarının filtresi ve sayfası adres çubuğunda durur: geri tuşu, yenileme ve paylaşılan bağlantı aynı listeyi açar.
const PAGE = 'sayfa'; // adreste 1'den başlar, API'de 0'dan

/** Adresten filtreleri ve sayfayı okur. Adreste olmayan filtre varsayılan değerini alır, bozuk sayfa ilk sayfadır. */
export function readListUrl(params, defaults) {
  const query = Object.fromEntries(Object.entries(defaults).map(([k, v]) => [k, params.get(k) ?? v]));
  const page = params.get(PAGE) ?? '';
  return { query, page: /^[1-9]\d{0,5}$/.test(page) ? Number(page) - 1 : 0 };
}

/**
 * Adresin sorgu kısmı. Yalnızca varsayılandan farklı olanlar yazılır. Varsayılanı dolu bir filtre boşaltıldıysa
 * ("Aktif" yerine "Tümü") boş değer de yazılır; yoksa adres yeniden açılınca varsayılana dönerdi.
 */
export function listSearch(query, page, defaults) {
  const params = new URLSearchParams();
  for (const [k, initial] of Object.entries(defaults)) {
    const value = (query[k] ?? '').trim();
    if (value !== initial) params.set(k, value);
  }
  if (page > 0) params.set(PAGE, String(page + 1));
  return params.toString();
}

/** Ayrıntı sayfasındaki "listeye dön" hedefi: listeden gelindiyse aynı filtre ve sayfa, değilse yalın liste. */
export const backToList = (pathname, location) => ({ pathname, search: location.state?.listSearch ?? '' });
