import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatUnit, formatDateTime, formatMoney, formatQty, TRANSFER_STATUSES } from '../../utils/format.js';

const FILTERS = [
  ['PROPOSED', 'Onay bekleyen öneriler'],
  ['APPROVED,SHIPPED', 'Sevk ve teslim'],
  ['', 'Tümü'],
];

/** Şubeler arası transferler (TRF-01..03): öneri, onay, yoldaki mal ve teslim. */
export default function TransfersPage() {
  const { hasRole, user } = useAuth();
  const [status, setStatus] = useState('PROPOSED');
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState(null);
  const transfers = useApi((signal) => api.get('/transfers', status ? { status } : undefined, { signal }), [status, reload]);
  const canDecide = hasRole('YONETICI') || hasRole('BOLGE_MUDURU');
  const list = transfers.data ?? [];

  const refresh = async () => {
    try {
      const { opened } = await api.post('/transfers/refresh');
      setMessage({ ok: true, text: opened > 0 ? `${opened} yeni öneri çıktı.` : 'Hesap yenilendi, yeni öneri yok.' });
      setReload((r) => r + 1);
    } catch (err) {
      setMessage({ ok: false, text: err.message });
    }
  };

  return (
    <>
      <div className="page-head">
        <h1>Transferler</h1>
        <div className="actions">
          {canDecide && <button type="button" onClick={refresh}>Önerileri yenile</button>}
          {hasRole('DEPO') && !user?.warehouseId && <Link className="button primary" to="/stok/transferler/yeni">Şubeye mal gönder</Link>}
        </div>
      </div>
      {message && <div className={message.ok ? 'info' : 'alert'}>{message.text}</div>}
      <section className="card">
        <div className="filters">
          <div className="tabs flat" role="group" aria-label="Duruma göre süz">
            {FILTERS.map(([value, label]) => (
              <button key={value} type="button" className={status === value ? 'active' : ''} aria-pressed={status === value}
                onClick={() => setStatus(value)}>
                {label}
              </button>
            ))}
          </div>
        </div>
        <DataState {...transfers}>
          {list.length === 0 ? (
            <p className="empty">
              {status === 'PROPOSED'
                ? 'Onay bekleyen öneri yok. Öneri, tarihi yaklaşan mal bir şubede elde kalacaksa ve aynı bölgede satabilecek şube varsa çıkar.'
                : 'Bu durumda transfer yok.'}
            </p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Gönderen</th>
                  <th>Alan</th>
                  <th>Mal</th>
                  <th className="num">Kurtarılan</th>
                  <th>Durum</th>
                  <th>Tarih</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {list.map((t) => (
                  <tr key={t.id}>
                    <td>{t.from.name}</td>
                    <td>{t.to.name}</td>
                    <td>
                      {t.lines.slice(0, 2).map((l) => <div key={l.id}>{formatQty(l.quantity)} {formatUnit(l.unitCode)} {l.productName}</div>)}
                      {t.lines.length > 2 && <small className="muted">ve {t.lines.length - 2} satır daha</small>}
                    </td>
                    <td className="num">{t.calculation ? `${formatMoney(t.calculation.savedTry)} ₺` : ''}</td>
                    <td>
                      <span className={`badge ${TRANSFER_STATUSES[t.status][1]}`}>{TRANSFER_STATUSES[t.status][0]}</span>
                      {t.openDifference && <> <span className="badge bad">Eksik teslim</span></>}
                    </td>
                    <td>{formatDateTime(t.receivedAt ?? t.shippedAt ?? t.createdAt)}</td>
                    <td><Link to={`/stok/transferler/${t.id}`}>{t.transferNo ?? (t.status === 'PROPOSED' ? 'Hesabı gör' : 'Aç')}</Link></td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </DataState>
      </section>
    </>
  );
}
