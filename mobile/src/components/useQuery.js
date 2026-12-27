import { useFocusEffect } from '@react-navigation/native';
import { useCallback, useRef, useState } from 'react';
import { createQueryRunner, INITIAL } from '../lib/queryRunner';

/**
 * Veri çekme kancası: yükleniyor / hata / yenile (aşağı çekerek yenileme için). Ekrana geri dönülünce veri sessizce
 * yenilenir; yoksa tahsilattan sonra cari kartta eski bakiye kalırdı.
 */
export function useQuery(fetcher, deps = []) {
  const [state, setState] = useState(INITIAL);
  const [runner] = useState(() => createQueryRunner(setState));
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const run = useCallback((mode) => runner.run(fetcher, mode), deps);
  const loaded = useRef(null);

  useFocusEffect(useCallback(() => {
    run(loaded.current === run ? 'silent' : 'load');
    loaded.current = run;
  }, [run]));

  return { ...state, refresh: () => run('refresh') };
}
