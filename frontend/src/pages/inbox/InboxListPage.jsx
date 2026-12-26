import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Pager from '../../components/Pager.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatAmount, formatDate, INBOX_SOURCES, INBOX_STATUSES, PROFILES } from '../../utils/format.js';

function Deadline({ row }) {
  if (row.daysLeft === null || row.daysLeft === undefined) return <span className="muted">—</span>;
  const cls = row.daysLeft < 0 ? 'debt' : row.daysLeft <= 2 ? 'warn-text' : '';
  return (
    <span className={cls}>
      {formatDate(row.responseDeadline)} ({row.daysLeft < 0 ? 'doldu' : `${row.daysLeft} gün`})
    </span>
  );
}

export default function InboxListPage() {
  const { hasRole } = useAuth();
  const [filters, setFilters] = useState({ openOnly: 'true', status: '', source: '' });
  const [page, setPage] = useState(0);
  const params = { page, size: 20, openOnly: filters.openOnly };
  if (filters.status) params.status = filters.status;
  if (filters.source) params.source = filters.source;
  const result = useApi((signal) => api.get('/inbox', params, { signal }), [page, filters.openOnly, filters.status, filters.source]);
  const set = (k) => (e) => {
    setPage(0);
    setFilters({ ...filters, [k]: e.target.value });
  };

  return (
    <>
      <div className="page-head">
        <h1>Gelen Faturalar</h1>
        <div className="actions">
          {(hasRole('MUHASEBE') || hasRole('YONETICI')) && (
            <Link className="button" to="/gelen-kutusu/posta">
              Postadan gelenler
            </Link>
          )}
          {(hasRole('MUHASEBE') || hasRole('YONETICI')) && (
            <Link className="button" to="/gelen-kutusu/e-fatura">
              e-Fatura al (XML)
            </Link>
          )}
          {hasRole('MUHASEBE') && (
            <Link className="button primary" to="/gelen-kutusu/yeni">
              + Kâğıt / e-posta fatura
            </Link>
          )}
        </div>
      </div>
      <div className="filters card">
        <select value={filters.openOnly} onChange={set('openOnly')}>
          <option value="true">Açık belgeler</option>
          <option value="false">Tümü</option>
        </select>
        <select value={filters.status} onChange={set('status')}>
          <option value="">Tüm durumlar</option>
          {Object.entries(INBOX_STATUSES).map(([k, v]) => (
            <option key={k} value={k}>
              {v}
            </option>
          ))}
        </select>
        <select value={filters.source} onChange={set('source')}>
          <option value="">Tüm kaynaklar</option>
          {Object.entries(INBOX_SOURCES).map(([k, v]) => (
            <option key={k} value={k}>
              {v}
            </option>
          ))}
        </select>
      </div>
      <section className="card">
        <DataState {...result}>
          {result.data?.items.length === 0 ? (
            <p className="muted">Gelen kutusu boş.</p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Fatura no</th>
                  <th>Gönderen</th>
                  <th>Kaynak</th>
                  <th>Tarih</th>
                  <th className="num">Tutar</th>
                  <th>Yanıt süresi</th>
                  <th>Kontrol</th>
                  <th>Sorumlu</th>
                  <th>Durum</th>
                </tr>
              </thead>
              <tbody>
                {result.data?.items.map((d) => (
                  <tr key={d.id}>
                    <td>
                      <Link to={`/gelen-kutusu/${d.id}`}>{d.invoiceNo}</Link>
                    </td>
                    <td>
                      {d.partyCode ? <b>{d.partyCode}</b> : <span className="debt">Eşleşmedi</span>} {d.senderTitle}{' '}
                      <small className="muted">{d.senderTaxId}</small>
                    </td>
                    <td>
                      {INBOX_SOURCES[d.source]}
                      {d.profile && <small className="muted"> · {PROFILES[d.profile]}</small>}
                    </td>
                    <td>{formatDate(d.issueDate)}</td>
                    <td className="num">
                      {formatAmount(d.payableAmount, d.currencyCode)}
                    </td>
                    <td>
                      <Deadline row={d} />
                    </td>
                    <td>
                      {d.failedChecks > 0 && <span className="badge inv-error">{d.failedChecks} hata</span>}
                      {d.warnings > 0 && <span className="badge inv-draft">{d.warnings} uyarı</span>}
                      {d.failedChecks === 0 && d.warnings === 0 && <span className="badge inv-accepted">Temiz</span>}
                    </td>
                    <td>{d.assignedToName ?? '—'}</td>
                    <td>
                      <span className={`badge ib-${d.status.toLowerCase()}`}>{INBOX_STATUSES[d.status]}</span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          {result.data && <Pager {...result.data} onChange={setPage} />}
        </DataState>
      </section>
    </>
  );
}
