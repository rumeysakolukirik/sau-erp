import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { listSearch, readListUrl } from '../utils/listUrl.js';

/**
 * Filtresi ve sayfası adres çubuğunda duran liste. filters formda yazılan, query uygulanmış olandır; API'ye query gider.
 * defaults bileşenin dışında sabit olmalıdır. linkState, kayıt bağlantılarına verilir ve "listeye dön" için kullanılır.
 */
export function useListFilters(defaults) {
  const [params, setParams] = useSearchParams();
  const url = params.toString();
  const { query, page } = readListUrl(params, defaults);
  const [filters, setFilters] = useState(query);

  // Geri/ileri tuşu veya menü adresi değiştirince form kutuları da adrese uyar
  useEffect(() => {
    setFilters(readListUrl(new URLSearchParams(url), defaults).query);
  }, [url, defaults]);

  // Aynı filtreyle yeniden aranırsa geçmişe ikinci bir kayıt eklenmez; geri tuşu tek basışta çalışır
  const go = (search) => search !== url && setParams(search);

  return {
    filters,
    setFilters,
    query,
    page,
    url,
    apply: (next) => go(listSearch(next, 0, defaults)),
    setPage: (next) => go(listSearch(query, next, defaults)),
    linkState: { listSearch: url ? `?${url}` : '' },
  };
}
