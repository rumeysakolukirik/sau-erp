import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import Pager from '../../components/Pager.jsx';
import { useApi } from '../../hooks/useApi.js';
import { EMAIL_KINDS, EMAIL_STATUSES, fieldErrors } from '../../utils/format.js';

/** Seçilen e-postanın içeriği; taslaksa düzenlenir ve onaylanır (EPS-02). */
function EmailPanel({ id, onChanged, onClose }) {
  const [reload, setReload] = useState(0);
  const mail = useApi(() => api.get(`/emails/${id}`), [id, reload]);
  return (
    <section className="card">
      <DataState {...mail}>
        {mail.data && <EmailContent key={`${id}-${reload}`} detail={mail.data} onClose={onClose}
          onChanged={(text) => { setReload((r) => r + 1); onChanged(text); }} />}
      </DataState>
    </section>
  );
}

function EmailContent({ detail, onChanged, onClose }) {
  const m = detail.email;
  const draft = m.status === 'DRAFT';
  const [form, setForm] = useState({ to: m.recipient ?? '', subject: m.subject, body: detail.body });
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const [busy, setBusy] = useState(false);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  const run = async (fn) => {
    setBusy(true);
    setMessage(null);
    setErrors({});
    try {
      const res = await fn();
      onChanged(res.email.status === 'CANCELLED' && res.email.lastError ? res.email.lastError : null);
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
      setBusy(false);
    }
  };
  const approve = () => run(async () => {
    await api.put(`/emails/${m.id}`, form);
    return api.post(`/emails/${m.id}/approve`);
  });

  return (
    <>
      <div className="page-head">
        <h2>{EMAIL_KINDS[m.kind]} <span className={`badge em-${m.status.toLowerCase()}`}>{EMAIL_STATUSES[m.status]}</span></h2>
        <div className="actions">
          {m.invoiceId && <Link className="button" to={`/faturalar/${m.invoiceId}`}>Faturaya git</Link>}
          <button type="button" onClick={onClose}>Kapat</button>
        </div>
      </div>
      {message && <div className="alert" role="alert">{message}</div>}
      {m.lastError && <div className="alert">{m.lastError}</div>}
      {draft ? (
        <div className="form-grid">
          <Field label="Alıcı" required error={errors.to} wide><input type="email" value={form.to} onChange={set('to')} maxLength={200} /></Field>
          <Field label="Konu" required error={errors.subject} wide><input value={form.subject} onChange={set('subject')} maxLength={250} /></Field>
          <label className="field full">
            <span>Mesaj</span>
            <textarea rows={11} value={form.body} onChange={set('body')} maxLength={5000} />
            {errors.body && <small className="field-error">{errors.body}</small>}
          </label>
        </div>
      ) : (
        <>
          <p><b>{m.subject}</b><br /><span className="muted">{m.recipient}{m.attachmentName && ` · ek: ${m.attachmentName}`}</span></p>
          <pre className="mail-body">{detail.body}</pre>
        </>
      )}
      <div className="actions panel-actions">
        {draft && <button type="button" className="primary" disabled={busy || !form.to.trim()} onClick={approve}>Onayla ve gönder</button>}
        {draft && <button type="button" disabled={busy} onClick={() => run(() => api.put(`/emails/${m.id}`, form))}>Taslağı kaydet</button>}
        {m.status === 'FAILED' && <button type="button" className="primary" disabled={busy} onClick={() => run(() => api.post(`/emails/${m.id}/retry`))}>Yeniden dene</button>}
        {['DRAFT', 'PENDING', 'FAILED'].includes(m.status) && (
          <button type="button" disabled={busy} onClick={() => run(() => api.post(`/emails/${m.id}/cancel`))}>Gönderme</button>
        )}
      </div>
    </>
  );
}

export default function EmailsPage() {
  const [params, setParams] = useSearchParams();
  const status = params.get('durum') ?? '';
  const [page, setPage] = useState(0);
  const [reload, setReload] = useState(0);
  const [selected, setSelected] = useState(null);
  const [message, setMessage] = useState(null);
  const list = useApi((signal) => api.get('/emails', { page, size: 20, ...(status && { status }) }, { signal }), [status, page, reload]);

  const prepare = async () => {
    try {
      const res = await api.post('/emails/reminders/prepare');
      setMessage(res.created > 0 ? `${res.created} hatırlatma taslağı hazırlandı` : 'Bugün için yeni hatırlatma yok');
      setReload((r) => r + 1);
    } catch (err) {
      setMessage(err.message);
    }
  };
  const filter = (value) => {
    setParams(value ? { durum: value } : {});
    setPage(0);
    setSelected(null);
  };

  return (
    <>
      <div className="page-head">
        <h1>E-postalar</h1>
        <div className="actions">
          <button type="button" onClick={() => setReload((r) => r + 1)}>Yenile</button>
          <button type="button" onClick={prepare}>Vade hatırlatmalarını hazırla</button>
        </div>
      </div>
      {message && <div className="info">{message}</div>}
      {selected && <EmailPanel id={selected} onClose={() => setSelected(null)}
        onChanged={(text) => { setMessage(text); setReload((r) => r + 1); }} />}
      <section className="card">
        <div className="tabs" role="group" aria-label="Duruma göre süz">
          {['', 'DRAFT', 'PENDING', 'SENT', 'FAILED', 'CANCELLED'].map((s) => (
            <button key={s} type="button" className={status === s ? 'active' : ''} aria-pressed={status === s} onClick={() => filter(s)}>
              {s ? EMAIL_STATUSES[s] : 'Tümü'}
            </button>
          ))}
        </div>
        <DataState loading={list.loading && !list.data} error={list.error}>
          {list.data?.items.length === 0 && <p className="empty">Bu durumda e-posta yok.</p>}
          {list.data?.items.length > 0 && (
            <table>
              <thead>
                <tr><th>Tarih</th><th>Tür</th><th>Alıcı</th><th>Konu</th><th>Durum</th></tr>
              </thead>
              <tbody>
                {list.data.items.map((m) => (
                  <tr key={m.id}>
                    <td>{new Date(m.sentAt ?? m.createdAt).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'short' })}</td>
                    <td>{EMAIL_KINDS[m.kind]}</td>
                    <td>
                      {m.partyId && <div><Link to={`/cari/${m.partyId}`}>{m.partyName}</Link></div>}
                      {m.recipient ?? <span className="debt">Adres yok</span>}
                    </td>
                    <td><button type="button" className="link-button left" onClick={() => setSelected(m.id)}>{m.subject}</button></td>
                    <td>
                      <span className={`badge em-${m.status.toLowerCase()}`}>{EMAIL_STATUSES[m.status]}</span>
                      {m.lastError && <div className="muted"><small>{m.lastError}</small></div>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          {list.data && <Pager page={list.data.page} totalPages={list.data.totalPages} totalItems={list.data.totalItems} onChange={setPage} />}
        </DataState>
      </section>
    </>
  );
}
