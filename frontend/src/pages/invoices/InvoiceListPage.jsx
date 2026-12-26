import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Pager from '../../components/Pager.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatAmount, DOCUMENT_KINDS, formatDate, INVOICE_STATUSES, INVOICE_TYPES } from '../../utils/format.js';

export default function InvoiceListPage() {
  const { hasRole } = useAuth();
  const [filters, setFilters] = useState({ q: '', status: '' });
  const [query, setQuery] = useState(filters);
  const [page, setPage] = useState(0);
  const params = { page, size: 20 };
  if (query.q) params.q = query.q;
  if (query.status) params.status = query.status;
  const result = useApi((signal) => api.get('/invoices', params, { signal }), [page, query.q, query.status]);

  return (
    <>
      <div className="page-head">
        <h1>Satış Faturaları</h1>
        {(hasRole('SATIS') || hasRole('MUHASEBE')) && (
          <Link className="button primary" to="/faturalar/yeni">
            + Yeni fatura
          </Link>
        )}
      </div>
      <form
        className="filters card"
        onSubmit={(e) => {
          e.preventDefault();
          setPage(0);
          setQuery(filters);
        }}
      >
        <input placeholder="Fatura no" value={filters.q} onChange={(e) => setFilters({ ...filters, q: e.target.value })} />
        <select value={filters.status} onChange={(e) => setFilters({ ...filters, status: e.target.value })}>
          <option value="">Tüm durumlar</option>
          {Object.entries(INVOICE_STATUSES)
            .filter(([k]) => k !== 'REGISTERED')
            .map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
        </select>
        <button type="submit">Ara</button>
      </form>
      <section className="card">
        <DataState {...result}>
          <table>
            <thead>
              <tr>
                <th>No</th>
                <th>Tarih</th>
                <th>Vade</th>
                <th>Cari</th>
                <th>Tip</th>
                <th>Belge</th>
                <th className="num">Tutar</th>
                <th>Durum</th>
              </tr>
            </thead>
            <tbody>
              {result.data?.items.map((i) => (
                <tr key={i.id} className={i.status === 'CANCELLED' || i.status === 'REJECTED' ? 'inactive' : ''}>
                  <td>
                    <Link to={`/faturalar/${i.id}`}>{i.invoiceNo ?? 'Taslak'}</Link>
                  </td>
                  <td>{formatDate(i.issueDate)}</td>
                  <td>{formatDate(i.dueDate)}</td>
                  <td>
                    {i.partyCode} · {i.partyName}
                  </td>
                  <td>{INVOICE_TYPES[i.invoiceType]}</td>
                  <td>{i.documentKind ? DOCUMENT_KINDS[i.documentKind] : '—'}</td>
                  <td className="num">
                    {formatAmount(i.payableAmount, i.currencyCode)}
                  </td>
                  <td>
                    <span className={`badge inv-${i.status.toLowerCase()}`}>{INVOICE_STATUSES[i.status]}</span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {result.data && <Pager {...result.data} onChange={setPage} />}
        </DataState>
      </section>
    </>
  );
}
