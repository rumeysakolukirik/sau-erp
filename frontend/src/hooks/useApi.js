import { useEffect, useState } from 'react';

/**
 * Bileşen yüklendiğinde (ve deps değişince) bir API çağrısı yapar.
 * fetcher'a verilen signal, deps değişince veya sayfadan çıkınca eski isteği iptal eder:
 * useApi((signal) => api.get('/parties', params, { signal }), [params.q])
 */
export function useApi(fetcher, deps = []) {
  const [state, setState] = useState({ data: null, error: null, loading: true });

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    setState((s) => ({ ...s, loading: true, error: null }));
    // Sinyali kullanmayan çağrılarda da geç gelen eski yanıt ekrana yazılmaz
    fetcher(signal)
      .then((data) => !signal.aborted && setState({ data, error: null, loading: false }))
      .catch((error) => !signal.aborted && setState({ data: null, error, loading: false }));
    return () => controller.abort();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);

  return state;
}
