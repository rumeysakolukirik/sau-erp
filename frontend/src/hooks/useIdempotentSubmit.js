import { useState } from 'react';
import { newIdempotencyKey } from '../utils/idempotency.js';

/**
 * Kayıttan sonra açık kalan formlar için çift kayıt koruması. Anahtar form açılınca üretilir; hata veya kopan bağlantıda
 * aynı kalır (ilk istek sunucuya ulaşmış olabilir), kayıt başarılı olunca yenilenir (sıradaki kayıt yeni bir istektir).
 *
 * submit, isteği anahtarla gönderir: `await submit((options) => api.post(yol, gövde, options))`. Hata çağırana iletilir.
 */
export function useIdempotentSubmit() {
  const [idempotencyKey, setKey] = useState(() => newIdempotencyKey());
  const [saving, setSaving] = useState(false);

  const submit = async (send) => {
    setSaving(true);
    try {
      const result = await send({ idempotencyKey });
      setKey(newIdempotencyKey());
      return result;
    } finally {
      setSaving(false);
    }
  };

  return { submit, saving };
}
