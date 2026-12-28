// Saf JS: useQuery kancasının durum geçişleri, Node'da test edilebilsin diye ayrı.

export const INITIAL = { data: null, error: null, loading: true, refreshing: false };

/**
 * Yalnızca en son isteğin yanıtı ekrana yazılır. mode: 'load' yeni sorgu (eski veri silinir), 'refresh' aşağı çekerek
 * yenileme, 'silent' ekrana geri dönüldüğünde simge göstermeden yenileme.
 */
export function createQueryRunner(setState) {
  let latest = 0;
  return {
    async run(fetcher, mode = 'load') {
      latest += 1;
      const mine = latest;
      setState((s) => (mode === 'load' ? INITIAL
        : { ...s, error: null, loading: mode === 'silent' && s.data === null, refreshing: mode === 'refresh' }));
      try {
        const data = await fetcher();
        if (mine === latest) setState({ data, error: null, loading: false, refreshing: false });
      } catch (error) {
        if (mine === latest) setState((s) => ({ ...s, error, loading: false, refreshing: false }));
      }
    },
  };
}
