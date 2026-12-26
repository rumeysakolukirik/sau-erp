import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { fieldErrors, formatDate, formatMoney } from '../../utils/format.js';
import { closingText, FINDING_STATUSES, isClosed, ROLE_NAMES } from './radar.js';

/** Seçilen bulgu: kanıt belgesi, önerilen adım ve karar. */
export default function FindingPanel({ id, onChanged, onClose }) {
  const [reload, setReload] = useState(0);
  const finding = useApi(() => api.get(`/radar/findings/${id}`), [id, reload]);
  return (
    <section className="card">
      <DataState loading={finding.loading && !finding.data} error={finding.error}>
        {finding.data && <Finding key={`${id}-${reload}`} f={finding.data} onClose={onClose}
          onChanged={() => { setReload((r) => r + 1); onChanged(); }} />}
      </DataState>
    </section>
  );
}

function Finding({ f, onChanged, onClose }) {
  const { hasRole } = useAuth();
  const navigate = useNavigate();
  const [mode, setMode] = useState(null);   // null | 'resolve' | 'false-alarm'
  const [text, setText] = useState('');
  const [recovered, setRecovered] = useState('');
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const [busy, setBusy] = useState(false);
  const closed = isClosed(f);
  const waiting = Boolean(f.falseAlarmRequestedById) && !closed;
  const url = `/radar/findings/${f.id}`;

  const run = async (fn) => {
    setBusy(true);
    setMessage(null);
    setErrors({});
    try {
      await fn();
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
      setBusy(false);
    }
  };
  const act = (path, body) => run(async () => {
    await api.post(`${url}/${path}`, body);
    onChanged();
  });
  const submit = (e) => {
    e.preventDefault();
    if (mode === 'resolve') act('resolve', { note: text, recoveredTry: recovered === '' ? null : Number(recovered) });
    else act('false-alarm', { reason: text });
  };

  return (
    <>
      <div className="page-head">
        <h2>{f.ruleTitle} <span className={`badge rf-${f.status.toLowerCase()}`}>{FINDING_STATUSES[f.status]}</span></h2>
        <button type="button" onClick={onClose}>Kapat</button>
      </div>
      {message && <div className="alert" role="alert">{message}</div>}
      <p>{f.detail}</p>
      <dl className="dl">
        <dt>TL etkisi</dt>
        <dd><b>{formatMoney(f.amountTry)} ₺</b></dd>
        <dt>Kanıt belgesi</dt>
        <dd><Link to={f.link}>{f.docNo}</Link></dd>
        <dt>Son tarih</dt>
        <dd>{formatDate(f.dueDate)}</dd>
        <dt>Sorumlu</dt>
        <dd>{f.assignedToName ?? ROLE_NAMES[f.assignedRole]}</dd>
        {!closed && (<><dt>Önerilen adım</dt><dd>{f.suggestion}</dd></>)}
        {closed && (<><dt>Sonuç</dt><dd>{closingText(f)}</dd></>)}
        {Number(f.recoveredTry) > 0 && (<><dt>Kazanılan</dt><dd>{formatMoney(f.recoveredTry)} ₺</dd></>)}
      </dl>
      {waiting && (
        <div className="notice">
          {f.falseAlarmRequestedByName} bu bulguya yanlış alarm dedi: “{f.falseAlarmReason}”. Tutar yüksek olduğu için başka biri onaylamalı.
          <div className="actions panel-actions">
            <button type="button" disabled={busy} onClick={() => act('false-alarm/decision?approved=true')}>Yanlış alarmı onayla</button>
            <button type="button" disabled={busy} onClick={() => act('false-alarm/decision?approved=false')}>Geri çevir</button>
          </div>
        </div>
      )}
      {!closed && mode === null && (
        <div className="actions panel-actions">
          {f.ruleCode === 'KR-11' && <Link className="button primary" to="/stok/transferler">Transfer önerilerine bak</Link>}
          {f.ruleCode === 'KR-01' && hasRole('MUHASEBE') && (
            <button type="button" className="primary" disabled={busy} onClick={() => run(async () => {
              const res = await api.post(`${url}/invoice-draft`);
              navigate(`/faturalar/${res.invoiceId}`);
            })}>
              Fatura taslağı hazırla
            </button>
          )}
          {f.status !== 'IN_REVIEW' && <button type="button" disabled={busy} onClick={() => act('take')}>İncelemeye al</button>}
          <button type="button" onClick={() => setMode('resolve')}>Çözüldü</button>
          {!waiting && <button type="button" onClick={() => setMode('false-alarm')}>Yanlış alarm</button>}
        </div>
      )}
      {mode && (
        <form onSubmit={submit} className="panel-actions">
          <div className="form-grid">
            <Field label={mode === 'resolve' ? 'Nasıl çözüldü?' : 'Neden yanlış alarm?'} required wide error={errors.note ?? errors.reason}>
              <input value={text} onChange={(e) => setText(e.target.value)} maxLength={500} autoFocus />
            </Field>
            {mode === 'resolve' && (
              <Field label="Kazanılan tutar (TL, varsa)" error={errors.recoveredTry}>
                <input type="number" min="0" step="0.01" value={recovered} onChange={(e) => setRecovered(e.target.value)} />
              </Field>
            )}
          </div>
          <div className="actions panel-actions">
            <button type="submit" className="primary" disabled={busy || !text.trim()}>Kaydet</button>
            <button type="button" onClick={() => setMode(null)}>Vazgeç</button>
          </div>
        </form>
      )}
    </>
  );
}
