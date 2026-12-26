import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatMoney } from '../../utils/format.js';
import { localIsoDate } from '../../utils/returnDraft.js';

/** Alacak / borç yaşlandırma (RAP-03): açık faturaların vade dilimleri, TL. */
export default function AgingPage() {
  const [direction, setDirection] = useState('COLLECTION');
  const [asOf, setAsOf] = useState(localIsoDate());
  const rows = useApi((signal) => api.get('/finance/aging', { direction, asOf }, { signal }), [direction, asOf]);
  const cols = [['notDue', 'Vadesi gelmemiş'], ['days0to30', '1–30'], ['days31to60', '31–60'], ['days61to90', '61–90'], ['over90', '90+']];
  const sum = (k) => (rows.data ?? []).reduce((s, r) => s + Number(r[k]), 0);

  return (
    <>
      <div className="page-head">
        <h1>Yaşlandırma</h1>
        <div className="filters">
          <select value={direction} onChange={(e) => setDirection(e.target.value)}>
            <option value="COLLECTION">Alacaklar (müşteriler)</option>
            <option value="PAYMENT">Borçlar (tedarikçiler)</option>
          </select>
          <input type="date" value={asOf} onChange={(e) => setAsOf(e.target.value)} />
        </div>
      </div>
      <section className="card">
        <DataState {...rows}>
          <table>
            <thead>
              <tr>
                <th>Cari</th>
                {cols.map(([k, l]) => <th key={k} className="num">{l}</th>)}
                <th className="num">Toplam</th>
              </tr>
            </thead>
            <tbody>
              {rows.data?.map((r) => (
                <tr key={r.partyId}>
                  <td><Link to={`/cari/${r.partyId}`}>{r.partyCode}</Link> · {r.partyName}</td>
                  {cols.map(([k]) => (
                    <td key={k} className={`num ${k === 'over90' && Number(r[k]) > 0 ? 'debt' : ''}`}>
                      {Number(r[k]) ? formatMoney(r[k]) : ''}
                    </td>
                  ))}
                  <td className="num"><b>{formatMoney(r.total)}</b></td>
                </tr>
              ))}
            </tbody>
            <tfoot>
              <tr>
                <th>Toplam</th>
                {cols.map(([k]) => <th key={k} className="num">{formatMoney(sum(k))}</th>)}
                <th className="num">{formatMoney(sum('total'))}</th>
              </tr>
            </tfoot>
          </table>
        </DataState>
      </section>
    </>
  );
}
