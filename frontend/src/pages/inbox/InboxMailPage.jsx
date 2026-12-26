import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Pager from '../../components/Pager.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatDateTime, MAIL_FILE_STATUSES } from '../../utils/format.js';

function MailboxState({ state }) {
  if (!state) return null;
  if (!state.configured) {
    return (
      <div className="notice" role="status">
        Fatura posta kutusu tanımlı değil. Bağlantı bilgileri <code>.env</code> dosyasındaki <code>MAIL_INBOX_</code> satırlarına yazılır.
      </div>
    );
  }
  return (
    <>
      {state.lastError && <div className="alert" role="alert">{state.lastError}</div>}
      <p className="muted">
        “{state.folder}” klasörü 5 dakikada bir okunur.{' '}
        {state.lastSuccessAt ? `Son okuma ${formatDateTime(state.lastSuccessAt)}.` : 'Henüz okunmadı.'}
      </p>
    </>
  );
}

function resultText({ mails, files, failed }) {
  const text = mails === 0 ? 'Yeni fatura e-postası yok.' : `${mails} e-postadan ${files} dosya alındı.`;
  return failed ? `${text} ${failed} e-posta işlenemedi, yeniden denenecek.` : text;
}

/** Fatura posta kutusundan alınan ekler (EPS-04): bilgisi girilecekler ve göndereni onaylanacaklar. */
export default function InboxMailPage() {
  const { hasRole } = useAuth();
  const clerk = hasRole('MUHASEBE');
  const [openOnly, setOpenOnly] = useState(true);
  const [page, setPage] = useState(0);
  const [version, setVersion] = useState(0);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState(null);
  const [error, setError] = useState(null);
  const state = useApi(() => api.get('/inbox-mail/state'), [version]);
  const result = useApi((signal) => api.get('/inbox-mail', { openOnly, page, size: 20 }, { signal }), [openOnly, page, version]);

  const run = async (action) => {
    setBusy(true);
    setMessage(null);
    setError(null);
    try {
      setMessage(await action());
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
      setVersion((v) => v + 1);
    }
  };
  const fetchNow = () => run(async () => resultText(await api.post('/inbox-mail/fetch')));
  const release = (f) =>
    run(async () => {
      const r = await api.post(`/inbox-mail/${f.id}/release`);
      return r.status === 'IMPORTED' ? `${r.inboxInvoiceNo} gelen kutusuna alındı.` : `${f.fileName}: ${MAIL_FILE_STATUSES[r.status]}. ${r.reason ?? ''}`;
    });
  const dismiss = (f) =>
    run(async () => {
      await api.post(`/inbox-mail/${f.id}/dismiss`);
      return `${f.fileName} listeden kaldırıldı.`;
    });
  const show = (only) => () => {
    setPage(0);
    setOpenOnly(only);
  };

  return (
    <>
      <div className="page-head">
        <h1>Postadan Gelenler</h1>
        <div className="actions">
          <Link className="button" to="/gelen-kutusu">
            ‹ Gelen faturalar
          </Link>
          {clerk && state.data?.configured && (
            <button type="button" className="primary" disabled={busy} onClick={fetchNow}>
              {busy ? 'Bekleyin…' : 'Şimdi oku'}
            </button>
          )}
        </div>
      </div>
      <MailboxState state={state.data} />
      {error && <div className="alert" role="alert">{error}</div>}
      {message && <div className="info" role="status">{message}</div>}
      <section className="card">
        <div className="tabs" role="group" aria-label="Duruma göre süz">
          <button type="button" className={openOnly ? 'active' : ''} aria-pressed={openOnly} onClick={show(true)}>
            İşlem bekleyen{state.data ? ` (${state.data.openCount})` : ''}
          </button>
          <button type="button" className={openOnly ? '' : 'active'} aria-pressed={!openOnly} onClick={show(false)}>
            Tümü
          </button>
        </div>
        <DataState {...result}>
          {result.data?.items.length === 0 ? (
            <p className="muted">{openOnly ? 'İşlem bekleyen dosya yok.' : 'Henüz e-postayla dosya gelmedi.'}</p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Dosya</th>
                  <th>Gönderen</th>
                  <th>Geliş</th>
                  <th>Durum</th>
                  <th>Yapılacak</th>
                </tr>
              </thead>
              <tbody>
                {result.data?.items.map((f) => (
                  <tr key={f.id}>
                    <td>
                      {f.attachmentId ? (
                        <button
                          type="button"
                          className="link-button"
                          onClick={() => api.openBlob(`/attachments/${f.attachmentId}`).catch((e) => setError(e.message))}
                        >
                          {f.fileName}
                        </button>
                      ) : (
                        f.fileName
                      )}
                      <br />
                      <small className="muted">{f.subject}</small>
                    </td>
                    <td>
                      {f.partyCode ? <><b>{f.partyCode}</b> {f.partyName}</> : f.senderName ?? <span className="muted">İsimsiz</span>}
                      <br />
                      <small className="muted">{f.senderAddress}</small>
                    </td>
                    <td>{formatDateTime(f.sentAt)}</td>
                    <td>
                      <span className={`badge mf-${f.status.toLowerCase()}`}>{MAIL_FILE_STATUSES[f.status]}</span>
                      {f.reason && (
                        <>
                          <br />
                          <small className="muted">{f.reason}</small>
                        </>
                      )}
                    </td>
                    <td>
                      <div className="actions">
                        {f.inboxDocumentId && <Link to={`/gelen-kutusu/${f.inboxDocumentId}`}>{f.inboxInvoiceNo}</Link>}
                        {clerk && f.status === 'WAITING' && (
                          <Link className="button primary" to={`/gelen-kutusu/yeni?eposta=${f.id}`}>
                            Bilgileri gir
                          </Link>
                        )}
                        {clerk && f.status === 'QUARANTINED' && (
                          <button type="button" className="primary" disabled={busy} onClick={() => release(f)}>
                            Göndereni tanıyorum
                          </button>
                        )}
                        {clerk && (f.status === 'WAITING' || f.status === 'QUARANTINED') && (
                          <button type="button" disabled={busy} onClick={() => dismiss(f)}>
                            Fatura değil
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          {result.data && <Pager {...result.data} onChange={setPage} />}
        </DataState>
      </section>
      <p className="muted">
        Gönderen adresi tedarikçinin cari kartındaki e-posta ile aynıysa XML faturalar kendiliğinden gelen kutusuna düşer.
      </p>
    </>
  );
}
