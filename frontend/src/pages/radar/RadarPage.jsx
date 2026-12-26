import { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Icon from '../../components/Icon.jsx';
import Pager from '../../components/Pager.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatDate, formatMoney } from '../../utils/format.js';
import FindingPanel from './FindingPanel.jsx';
import { CATEGORIES, FINDING_STATUSES } from './radar.js';

const dateTime = (iso) => new Date(iso).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'short' });

function ScanInfo({ summary }) {
  const { lastScan, lastSuccessAt, overdueScan } = summary;
  if (!lastSuccessAt) return <span className="debt">Henüz başarılı tarama yok</span>;
  return (
    <span className={overdueScan || lastScan.status === 'FAILED' ? 'debt' : 'muted'}>
      Son başarılı tarama {dateTime(lastSuccessAt)}{lastScan.status === 'FAILED' && ' · son deneme hata verdi'}
    </span>
  );
}

function Totals({ summary, selected, onSelect }) {
  return (
    <div className="kpis">
      {summary.totals.map((t) => {
        const c = CATEGORIES[t.category];
        return (
          <button key={t.category} type="button" className={`kpi kpi-button ${selected === t.category ? 'selected' : ''}`}
            aria-pressed={selected === t.category} onClick={() => onSelect(selected === t.category ? '' : t.category)}>
            <span className={`kpi-icon ${c.tone}`}><Icon name={c.icon} size={22} /></span>
            <span className="kpi-body">
              <small>{c.label} · {t.count} bulgu</small>
              <b>{formatMoney(t.amountTry)} ₺</b>
              <small>{c.hint}</small>
            </span>
          </button>
        );
      })}
    </div>
  );
}

function Results({ summary }) {
  return (
    <section className="card">
      <h2>Sonuçlar</h2>
      <dl className="dl">
        <dt>Yanlış alarm oranı</dt>
        <dd>{summary.falseAlarmPercent === undefined ? 'Henüz karar verilen bulgu yok' : `%${summary.falseAlarmPercent.toLocaleString('tr-TR')} (hedef %20 altı)`}</dd>
        <dt>Aylık kazanım</dt>
        <dd>
          {summary.gains.length === 0 ? 'Henüz yok' : summary.gains.map((g) => (
            <div key={g.month}>{g.month}: <b>{formatMoney(g.recoveredTry)} ₺</b> <span className="muted">· {g.count} bulgu</span></div>
          ))}
        </dd>
      </dl>
    </section>
  );
}

/** Kaçak Radarı: kuralların bulduğu durumlar, TL etkisine göre. Toplamlar üç ayrı sınıftadır (RAD-08). */
export default function RadarPage() {
  const [params, setParams] = useSearchParams();
  const selected = params.get('bulgu');
  const includeMinor = params.get('kucuk') === '1';
  const [status, setStatus] = useState('');
  const [category, setCategory] = useState('');
  const [page, setPage] = useState(0);
  const [reload, setReload] = useState(0);
  const [scanning, setScanning] = useState(false);
  const [message, setMessage] = useState(null);
  const summary = useApi(() => api.get('/radar/summary'), [reload]);
  const list = useApi((signal) => api.get('/radar/findings', {
    page, size: 20, includeMinor, ...(status && { status }), ...(category && { category }),
  }, { signal }), [status, category, includeMinor, page, reload]);
  const s = summary.data;

  const setParam = (key, value) => {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value);
    else next.delete(key);
    setParams(next);
  };
  const scan = async () => {
    setScanning(true);
    setMessage(null);
    try {
      await api.post('/radar/scan');
    } catch (err) {
      setMessage(err.message);
    } finally {
      setScanning(false);
      setReload((r) => r + 1);
    }
  };

  return (
    <>
      <div className="page-head">
        <h1>Kaçak Radarı</h1>
        <div className="actions radar-actions">
          {s && <ScanInfo summary={s} />}
          <button type="button" onClick={scan} disabled={scanning}>{scanning ? 'Taranıyor…' : 'Şimdi tara'}</button>
        </div>
      </div>
      {message && <div className="alert" role="alert">{message}</div>}
      <DataState loading={summary.loading && !s} error={summary.error}>
        {s && <Totals summary={s} selected={category} onSelect={(c) => { setCategory(c); setPage(0); }} />}
      </DataState>
      <div className="dash-body">
        {selected && <FindingPanel id={selected} onClose={() => setParam('bulgu', null)} onChanged={() => setReload((r) => r + 1)} />}
        <section className="card">
          <div className="tabs" role="group" aria-label="Duruma göre süz">
            {['', 'WATCHING', 'RESOLVED', 'FALSE_ALARM'].map((v) => (
              <button key={v} type="button" className={status === v ? 'active' : ''} aria-pressed={status === v}
                onClick={() => { setStatus(v); setPage(0); }}>
                {v ? FINDING_STATUSES[v] : 'İşlem bekleyen'}{v === 'WATCHING' && s?.watching > 0 && ` (${s.watching})`}
              </button>
            ))}
          </div>
          <label className="check">
            <input type="checkbox" checked={includeMinor} onChange={(e) => { setParam('kucuk', e.target.checked ? '1' : null); setPage(0); }} />
            Küçük tutarlı fiyat bulgularını da göster{s?.minor > 0 && ` (${s.minor})`}
          </label>
          <DataState loading={list.loading && !list.data} error={list.error}>
            {list.data?.items.length === 0 && <p className="empty">Bu süzgeçte bulgu yok. Radar her gece ve belge onaylandıkça yeniden tarar.</p>}
            {list.data?.items.length > 0 && (
              <table>
                <thead>
                  <tr><th>Bulgu</th><th>Belge</th><th>Durum</th><th>Son tarih</th><th className="num">TL etkisi</th></tr>
                </thead>
                <tbody>
                  {list.data.items.map((f) => (
                    <tr key={f.id} className={String(f.id) === selected ? 'selected-row' : ''}>
                      <td>
                        <button type="button" className="link-button left" onClick={() => setParam('bulgu', String(f.id))}><b>{f.ruleTitle}</b></button>
                        <div className="muted"><small>{f.detail}</small></div>
                      </td>
                      <td>{f.docNo}</td>
                      <td>
                        <span className={`badge rf-${f.status.toLowerCase()}`}>{FINDING_STATUSES[f.status]}</span>
                        {Boolean(f.falseAlarmRequestedById) && f.status === 'IN_REVIEW' && <div><small className="warn-text">ikinci onay bekliyor</small></div>}
                      </td>
                      <td>{formatDate(f.dueDate)}</td>
                      <td className="num"><b>{formatMoney(f.amountTry)} ₺</b></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
            {list.data && <Pager {...list.data} onChange={setPage} />}
          </DataState>
        </section>
        {s && <Results summary={s} />}
      </div>
    </>
  );
}
