import { useCallback, useEffect, useState } from 'react';

/** Basit veri çekme kancası: yükleniyor / hata / yenile (aşağı çekerek yenileme için). */
export function useQuery(fetcher, deps = []) {
  const [state, setState] = useState({ data: null, error: null, loading: true, refreshing: false });

  const run = useCallback(async (refreshing = false) => {
    setState((s) => ({ ...s, loading: !refreshing && !s.data, refreshing, error: null }));
    try {
      const data = await fetcher();
      setState({ data, error: null, loading: false, refreshing: false });
    } catch (error) {
      setState((s) => ({ ...s, error, loading: false, refreshing: false }));
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);

  useEffect(() => {
    run(false);
  }, [run]);

  return { ...state, refresh: () => run(true) };
}
