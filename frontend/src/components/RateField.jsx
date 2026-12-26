import { useEffect, useRef } from 'react';
import { api } from '../api/client.js';
import { useApi } from '../hooks/useApi.js';
import { formatDate, formatQty } from '../utils/format.js';
import { nextRate } from '../utils/rateSuggestion.js';
import Field from './Field.jsx';

/** Döviz kuru kutusu: belge tarihine göre TCMB kurunu önerir. Öneri gelmezse kutu elle girişe açık kalır. */
export default function RateField({ currency, date, value, onChange, error }) {
  const { data, loading } = useApi((signal) => (date
    ? api.get('/definitions/exchange-rates/suggestion', { currency, date }, { signal })
    : Promise.resolve(null)), [currency, date]);
  const lastSuggested = useRef(null);

  useEffect(() => {
    if (loading) return;
    const next = nextRate(value, lastSuggested.current, data?.rate);
    lastSuggested.current = data?.rate ?? null;
    if (next !== value) onChange(next);
    // Yalnızca yeni öneri gelince çalışır: kullanıcı kutuyu silerse öneri geri yazılmaz
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [data, loading]);

  const different = data && Number(value) !== Number(data.rate);
  return (
    <Field label="Kur" required error={error}>
      <input type="number" step="0.000001" min="0" value={value} onChange={(e) => onChange(e.target.value)} />
      {!loading && (
        <small className="muted">
          {data ? `TCMB alış, ${formatDate(data.rateDate)}` : 'Bu tarih için TCMB kuru yok, kuru elle yazın.'}
          {different && (
            <>
              {`: ${formatQty(data.rate)} `}
              <button type="button" className="link-button" onClick={() => onChange(data.rate)}>Bu kuru kullan</button>
            </>
          )}
        </small>
      )}
    </Field>
  );
}
