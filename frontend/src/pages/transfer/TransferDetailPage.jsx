import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import ProcessSteps from '../../components/ProcessSteps.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatUnit, DIFFERENCE_KINDS, formatDate, formatMoney, formatQty, TRANSFER_STATUSES } from '../../utils/format.js';
import { calculationRows, savingText, transferSteps } from './transferView.js';
import { toast } from '../../utils/toast.js';

/** Bölge müdürünün gördüğü hesap: kaç koli, neden, kaç TL. */
function Calculation({ transfer }) {
  const c = transfer.calculation;
  const line = transfer.lines[0];
  return (
    <section className="card">
      <h2>Neden bu miktar?</h2>
      <p>
        {line.productName}, parti {line.lotNo}, son gün {formatDate(line.expiryDate)}. Öneri hesaplanırken <b>{c.daysLeft} gün</b> kalmıştı.
      </p>
      <table>
        <thead>
          <tr>
            <th>Şube</th>
            <th className="num">Eldeki</th>
            <th className="num">Günlük satış</th>
            <th className="num">{c.daysLeft} günde satılabilecek</th>
            <th className="num">Sonuç</th>
          </tr>
        </thead>
        <tbody>
          {calculationRows(transfer).map((r) => (
            <tr key={r.place}>
              <td>{r.place}</td>
              <td className="num">{formatQty(r.stock)}</td>
              <td className="num">{formatQty(r.daily)}</td>
              <td className="num">{formatQty(r.sellable)}</td>
              <td className="num"><b>{r.result}</b></td>
            </tr>
          ))}
        </tbody>
      </table>
      <div className="kpis transfer-result">
        <div className="kpi"><span className="kpi-body"><small>Önerilen transfer</small><strong>{formatQty(line.quantity)} {formatUnit(line.unitCode)}</strong></span></div>
        <div className="kpi"><span className="kpi-body"><small>Elde kalacak miktar</small><strong>{formatQty(c.wasteBefore)} yerine {formatQty(c.wasteAfter)}</strong></span></div>
        <div className="kpi"><span className="kpi-body"><small>Kurtarılan tutar</small><strong>{formatMoney(c.savedTry)} ₺</strong></span></div>
      </div>
      <p className="muted">{savingText(transfer)}</p>
      {Number(c.wasteAfter) > 0 && (
        <p className="notice">
          Transferden sonra {formatQty(c.wasteAfter)} {formatUnit(line.unitCode)} yine elde kalır. Bu miktar için indirim yapmayı veya tedarikçiye iadeyi değerlendirin.
        </p>
      )}
    </section>
  );
}

/** Teslim alan şube her satırda saydığı miktarı girer; başlangıçta gönderilen miktar yazılıdır. */
function Receive({ transfer, run }) {
  const [counts, setCounts] = useState(() => Object.fromEntries(transfer.lines.map((l) => [l.id, String(l.quantity)])));
  const missing = transfer.lines.some((l) => Number(counts[l.id]) < Number(l.quantity));
  return (
    <section className="card">
      <h2>Teslim al</h2>
      <p className="muted">Malı sayın ve saydığınız miktarı yazın. Stoğa yalnızca bu miktar girer.</p>
      <form className="form-grid" onSubmit={(e) => {
        e.preventDefault();
        run('receive', { lines: transfer.lines.map((l) => ({ lineId: l.id, quantity: counts[l.id] === '' ? null : Number(counts[l.id]) })) });
      }}>
        {transfer.lines.map((l) => (
          <Field key={l.id} label={`${l.productName}${l.lotNo ? `, parti ${l.lotNo}` : ''} (gönderilen ${formatQty(l.quantity)} ${formatUnit(l.unitCode)})`}>
            <input type="number" min="0" max={l.quantity} step="0.0001" value={counts[l.id]}
              onChange={(e) => setCounts({ ...counts, [l.id]: e.target.value })} />
          </Field>
        ))}
        {missing && <p className="notice wide">Eksik var. Fark, bölge müdürü nedenini açıklayana kadar açık kalır.</p>}
        <div className="wide actions"><button type="submit" className="primary">Teslim al</button></div>
      </form>
    </section>
  );
}

function Explain({ line, run }) {
  const [kind, setKind] = useState('WASTE');
  const [note, setNote] = useState('');
  return (
    <section className="card">
      <h2>Eksik teslimi açıkla: {formatQty(line.missing)} {formatUnit(line.unitCode)} {line.productName}</h2>
      <form className="form-grid" onSubmit={(e) => { e.preventDefault(); run('differences', { lineId: line.id, kind, note }); }}>
        <Field label="Nedeni" required>
          <select value={kind} onChange={(e) => setKind(e.target.value)}>
            {Object.entries(DIFFERENCE_KINDS).map(([k, label]) => <option key={k} value={k}>{label}</option>)}
          </select>
        </Field>
        <Field label="Açıklama" required wide><input value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} /></Field>
        <div className="wide actions"><button type="submit" className="primary">Farkı kapat</button></div>
      </form>
    </section>
  );
}

/** Karar, sevk ve vazgeçme düğmeleri. Ret ve iptal gerekçe ister. */
function Actions({ transfer, run }) {
  const can = (a) => transfer.actions.includes(a);
  const [reasonFor, setReasonFor] = useState(null);
  const [reason, setReason] = useState('');
  const [plate, setPlate] = useState('');
  if (!['APPROVE', 'SHIP'].some(can)) return null;
  return (
    <section className="card">
      <h2>{can('APPROVE') ? 'Kararınız' : 'Sevk'}</h2>
      {reasonFor ? (
        <form className="form-grid" onSubmit={(e) => { e.preventDefault(); run(reasonFor, { reason }); }}>
          <Field label={reasonFor === 'reject' ? 'Neden reddediyorsunuz?' : 'Neden vazgeçiliyor?'} required wide>
            <input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={500} />
          </Field>
          <div className="wide actions">
            <button type="submit" className="primary">{reasonFor === 'reject' ? 'Reddet' : 'Transferden vazgeç'}</button>
            <button type="button" onClick={() => setReasonFor(null)}>Geri dön</button>
          </div>
        </form>
      ) : can('APPROVE') ? (
        <>
          <p className="muted">Onaylayınca gönderen şubeye sevk işi düşer. Stok, mal sevk edilince değişir.</p>
          <div className="actions">
            <button type="button" className="primary" onClick={() => run('approve')}>Transferi onayla</button>
            <button type="button" onClick={() => setReasonFor('reject')}>Reddet</button>
          </div>
        </>
      ) : (
        <>
          <p className="muted">Sevk irsaliyesi numara alır ve mal {transfer.from.name} stoğundan düşer. Alan şube sayana kadar mal yolda görünür.</p>
          <div className="form-grid">
            <Field label="Araç plakası"><input value={plate} onChange={(e) => setPlate(e.target.value)} maxLength={20} /></Field>
          </div>
          <div className="actions panel-actions">
            <button type="button" className="primary" onClick={() => run('ship', { vehiclePlate: plate || null })}>İrsaliyeyi kes ve sevk et</button>
            <button type="button" onClick={() => setReasonFor('cancel')}>Vazgeç</button>
          </div>
        </>
      )}
    </section>
  );
}

/** Tamamlanınca kısa bildirim çıkan işlemler. */
const DONE = {
  approve: 'Transfer onaylandı',
  reject: 'Transfer reddedildi',
  cancel: 'Transfer iptal edildi',
  ship: 'Mal yola çıktı, irsaliye kesildi',
  receive: 'Sayım kaydedildi',
  differences: 'Fark nedeni kaydedildi',
};

export default function TransferDetailPage() {
  const { id } = useParams();
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState(null);
  const transfer = useApi(() => api.get(`/transfers/${id}`), [id, reload]);
  const t = transfer.data;

  const run = async (path, body) => {
    setMessage(null);
    try {
      await api.post(`/transfers/${id}/${path}`, body);
      if (DONE[path]) toast(DONE[path]);
      setReload((r) => r + 1);
    } catch (err) {
      setMessage([err.message, ...(err.details ?? []).map((d) => d.message)].join(' · '));
    }
  };

  return (
    <DataState {...transfer}>
      {t && (
        <>
          <div className="page-head">
            <div>
              <h1>{t.from.name} → {t.to.name}</h1>
              <span className={`badge ${TRANSFER_STATUSES[t.status][1]}`}>{TRANSFER_STATUSES[t.status][0]}</span>
              {t.openDifference && <> <span className="badge bad">Eksik teslim</span></>}
              {t.transferNo && <span className="muted"> · Sevk irsaliyesi {t.transferNo}</span>}
            </div>
            <div className="actions">
              {t.transferNo && (
                <button type="button" onClick={() => api.openBlob(`/transfers/${id}/pdf`).catch((e) => setMessage(e.message))}>
                  Sevk irsaliyesi (PDF)
                </button>
              )}
              <Link to="/stok/transferler">Listeye dön</Link>
            </div>
          </div>
          {message && <div className="alert">{message}</div>}
          {t.rejectReason && <p className="notice">{t.status === 'REJECTED' ? 'Ret nedeni' : 'Vazgeçme nedeni'}: {t.rejectReason}</p>}
          <ProcessSteps title="Transfer adımları" steps={transferSteps(t)} />
          {t.calculation && <Calculation transfer={t} />}
          <Actions key={t.status} transfer={t} run={run} />
          {t.actions.includes('RECEIVE') && <Receive transfer={t} run={run} />}
          {t.actions.includes('EXPLAIN') && t.lines.filter((l) => l.missing > 0 && !l.differenceKind).map((l) => <Explain key={l.id} line={l} run={run} />)}
          {!(t.calculation && t.status === 'PROPOSED') && (
            <section className="card">
              <h2>Mallar</h2>
              <table>
                <thead>
                  <tr><th>Ürün</th><th>Parti</th><th>Son tarih</th><th className="num">Gönderilen</th><th className="num">Teslim alınan</th><th>Fark</th></tr>
                </thead>
                <tbody>
                  {t.lines.map((l) => (
                    <tr key={l.id}>
                      <td><Link to={`/stok/urunler/${l.productId}`}>{l.productName}</Link></td>
                      <td>{l.lotNo ?? (t.status === 'APPROVED' ? 'Sevkte belirlenir' : '—')}</td>
                      <td>{formatDate(l.expiryDate)}</td>
                      <td className="num">{formatQty(l.quantity)} {formatUnit(l.unitCode)}</td>
                      <td className="num">{formatQty(l.receivedQuantity)}</td>
                      <td>{l.missing > 0 && `${formatQty(l.missing)} eksik: ${l.differenceKind ? `${DIFFERENCE_KINDS[l.differenceKind]}, ${l.differenceNote}` : 'açıklama bekliyor'}`}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {t.note && <p className="muted">Not: {t.note}</p>}
            </section>
          )}
        </>
      )}
    </DataState>
  );
}
