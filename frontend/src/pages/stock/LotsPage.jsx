import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatUnit, fieldErrors, formatDate, formatQty, LOT_STATUSES } from '../../utils/format.js';

const FILTERS = [
  ['', 'Tümü'],
  ['NEAR', 'Tarihi yaklaşan'],
  ['EXPIRED,SEPARATED', 'Tarihi geçen'],
];
const daysText = (d) => (d < 0 ? `${-d} gün geçti` : d === 0 ? 'bugün son gün' : `${d} gün`);

/** İmha veya TETT kararı; ikisi de neden ister. */
function LotAction({ lot, kind, onDone, onCancel }) {
  const waste = kind === 'waste';
  const [quantity, setQuantity] = useState(lot.quantity);
  const [note, setNote] = useState(waste ? 'Tarihi geçti' : '');
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);

  const submit = async (e) => {
    e.preventDefault();
    try {
      if (waste) {
        await api.post('/stock/lots/waste', { lotId: lot.lotId, warehouseId: lot.warehouseId, quantity: Number(quantity), description: note });
      } else {
        await api.post(`/stock/lots/${lot.lotId}/allow-sale`, { note });
      }
      onDone();
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  return (
    <section className="card">
      <h2>{waste ? 'İmha kaydı' : 'Satış kararı'}: {lot.productName}, parti {lot.lotNo}</h2>
      <p className="muted">
        {waste
          ? `${lot.warehouseName} stoğundan düşer ve fire olarak yazılır. Geri alınmaz.`
          : 'Tavsiye edilen tarihi geçen ürün hâlâ tüketilebilir durumdaysa satışa açabilirsiniz. Karar bütün depolarda geçerlidir.'}
      </p>
      {message && <div className="alert">{message}</div>}
      <form className="form-grid" onSubmit={submit}>
        {waste && (
          <Field label={`Miktar (${formatUnit(lot.unitCode)})`} required error={errors.quantity}>
            <input type="number" min="0" step="0.0001" value={quantity} onChange={(e) => setQuantity(e.target.value)} />
          </Field>
        )}
        <Field label="Neden" required error={errors.description ?? errors.note} wide>
          <input value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} />
        </Field>
        <div className="wide actions">
          <button type="submit" className="primary">{waste ? 'İmha et' : 'Satışa aç'}</button>
          <button type="button" onClick={onCancel}>Vazgeç</button>
        </div>
      </form>
    </section>
  );
}

/** Parti ve SKT listesi (SKT-01, SKT-04): tarihi en yakın olan üstte. */
export default function LotsPage() {
  const { hasRole } = useAuth();
  const [params] = useSearchParams();
  const highlighted = Number(params.get('parti'));
  const [status, setStatus] = useState('');
  const [warehouseId, setWarehouseId] = useState('');
  const [reload, setReload] = useState(0);
  const [action, setAction] = useState(null);
  const warehouses = useApi(() => api.get('/warehouses'));
  const lots = useApi(
    (signal) => api.get('/stock/lots', { ...(status && { status }), ...(warehouseId && { warehouseId }) }, { signal }),
    [status, warehouseId, reload],
  );

  return (
    <>
      <div className="page-head">
        <h1>Partiler ve SKT</h1>
        <small className="muted">Tarihi en yakın olan üstte</small>
      </div>
      {action && (
        <LotAction key={`${action.kind}${action.lot.lotId}${action.lot.warehouseId}`} {...action} onCancel={() => setAction(null)}
          onDone={() => { setAction(null); setReload((r) => r + 1); }} />
      )}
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
          <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)} aria-label="Depo veya şube">
            <option value="">Tüm depo ve şubeler</option>
            {warehouses.data?.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
          </select>
        </div>
        <DataState {...lots}>
          {lots.data?.length === 0 ? (
            <p className="empty">Bu seçime uyan parti yok. Parti, mal kabulünde girilen parti numarası ve tarihle oluşur.</p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Ürün</th>
                  <th>Parti no</th>
                  <th>Depo / şube</th>
                  <th className="num">Miktar</th>
                  <th>Tarih</th>
                  <th className="num">Kalan süre</th>
                  <th>Durum</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {lots.data?.map((l) => (
                  <tr key={`${l.lotId}-${l.warehouseId}`} className={l.lotId === highlighted ? 'selected-row' : ''}>
                    <td><Link to={`/stok/urunler/${l.productId}`}>{l.productName}</Link></td>
                    <td>{l.lotNo}</td>
                    <td>{l.warehouseName}</td>
                    <td className="num">{formatQty(l.quantity)} {formatUnit(l.unitCode)}</td>
                    <td>{formatDate(l.expiryDate)} <small className="muted">{l.expiryKind}</small></td>
                    <td className="num">{daysText(l.daysLeft)}</td>
                    <td><span className={`badge ${LOT_STATUSES[l.status][1]}`}>{LOT_STATUSES[l.status][0]}</span></td>
                    <td>
                      {l.daysLeft < 0 && hasRole('DEPO') && (
                        <button type="button" className="link-button danger" onClick={() => setAction({ lot: l, kind: 'waste' })}>İmha et</button>
                      )}
                      {l.status === 'SEPARATED' && hasRole('YONETICI') && (
                        <button type="button" className="link-button" onClick={() => setAction({ lot: l, kind: 'allow' })}>Karar ver</button>
                      )}
                    </td>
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
