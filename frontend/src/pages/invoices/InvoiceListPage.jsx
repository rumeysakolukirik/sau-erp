import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Pager from '../../components/Pager.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatAmount, DOCUMENT_KINDS, formatDate, INVOICE_STATUSES, INVOICE_TYPES } from '../../utils/format.js';
import { dateRangeError, EMPTY_INVOICE_FILTERS, invoiceListParams, presetRange } from '../../utils/invoiceFilters.js';

export default function InvoiceListPage() {
  const { hasRole } = useAuth();
  const [filters, setFilters] = useState(EMPTY_INVOICE_FILTERS);
  const [query, setQuery] = useState(filters);
  const [page, setPage] = useState(0);
  const params = invoiceListParams(query, page);
  const result = useApi((signal) => api.get('/invoices', params, { signal }), [page, query.q, query.status, query.from, query.to]);
  const rangeError = dateRangeError(filters.from, filters.to);
  const apply = (next) => {
    setPage(0);
    setQuery(next);
  };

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
          if (!rangeError) apply(filters);
        }}
      >
        <input
          placeholder="Fatura no, cari kodu veya unvanı"
          aria-label="Fatura no, cari kodu veya unvanı ile ara"
          value={filters.q}
          onChange={(e) => setFilters({ ...filters, q: e.target.value })}
        />
        <select
          aria-label="Fatura durumu"
          value={filters.status}
          onChange={(e) => setFilters({ ...filters, status: e.target.value })}
        >
          <option value="">Tüm durumlar</option>
          {Object.entries(INVOICE_STATUSES)
            .filter(([k]) => k !== 'REGISTERED')
            .map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
        </select>
        <input
          type="date"
          aria-label="Fatura tarihi başlangıç"
          title="Fatura tarihi başlangıç"
          value={filters.from}
          max={filters.to || undefined}
          aria-invalid={rangeError ? 'true' : undefined}
          aria-describedby={rangeError ? 'invoice-range-error' : undefined}
          onChange={(e) => setFilters({ ...filters, from: e.target.value })}
        />
        <input
          type="date"
          aria-label="Fatura tarihi bitiş"
          title="Fatura tarihi bitiş"
          value={filters.to}
          min={filters.from || undefined}
          aria-invalid={rangeError ? 'true' : undefined}
          onChange={(e) => setFilters({ ...filters, to: e.target.value })}
        />
        <select
          aria-label="Hazır tarih aralığı"
          value=""
          onChange={(e) => {
            if (!e.target.value) return;
            const next = { ...filters, ...presetRange(e.target.value) };
            setFilters(next);
            apply(next);
          }}
        >
          <option value="">Hazır aralık…</option>
          <option value="thisMonth">Bu ay</option>
          <option value="lastMonth">Geçen ay</option>
          <option value="thisYear">Bu yıl</option>
        </select>
        <button type="submit" disabled={Boolean(rangeError)}>
          Ara
        </button>
        {(query.q || query.status || query.from || query.to) && (
          <button
            type="button"
            onClick={() => {
              setFilters(EMPTY_INVOICE_FILTERS);
              apply(EMPTY_INVOICE_FILTERS);
            }}
          >
            Temizle
          </button>
        )}
        {rangeError && (
          <span id="invoice-range-error" className="field-error" role="alert">
            {rangeError}
          </span>
        )}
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
