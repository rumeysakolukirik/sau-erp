import { useApi } from '../hooks/useApi.js';
import { api } from '../api/client.js';
import { EMAIL_KINDS, EMAIL_STATUSES } from '../utils/format.js';

/** Cari veya faturaya bağlı e-postalar ve gönderim sonucu (EPS-01). */
export default function EmailHistory({ path, reloadKey }) {
  const mails = useApi(() => api.get(path), [path, reloadKey]);
  return (
    <section className="card">
      <h2>E-postalar</h2>
      {mails.error && <div className="alert">{mails.error.message}</div>}
      {mails.data?.length === 0 && <p className="muted">Henüz e-posta gönderilmedi. “E-posta gönder” düğmesiyle PDF ekli gönderebilirsiniz.</p>}
      <ul className="timeline">
        {mails.data?.map((m) => (
          <li key={m.id}>
            <b>{EMAIL_KINDS[m.kind]}</b> <span className={`badge em-${m.status.toLowerCase()}`}>{EMAIL_STATUSES[m.status]}</span>
            <div className="muted">
              {m.recipient ?? 'Adres yok'} · {new Date(m.sentAt ?? m.createdAt).toLocaleString('tr-TR')}
              {m.lastError && ` · ${m.lastError}`}
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}
