import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Pager from '../../components/Pager.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { LEGAL_TYPES, PARTY_ROLES } from '../../utils/format.js';

export default function PartyListPage() {
  const { hasRole } = useAuth();
  const [filters, setFilters] = useState({ q: '', role: '', active: 'true' });
  const [query, setQuery] = useState(filters);
  const [page, setPage] = useState(0);

  const params = { page, size: 20 };
  if (query.q) params.q = query.q;
  if (query.role) params.role = query.role;
  if (query.active) params.active = query.active;
  const result = useApi((signal) => api.get('/parties', params, { signal }), [page, query.q, query.role, query.active]);

  const submit = (e) => {
    e.preventDefault();
    setPage(0);
    setQuery(filters);
  };
  const canCreate = hasRole('YONETICI') || hasRole('MUHASEBE') || hasRole('SATIS');

  return (
    <>
      <div className="page-head">
        <h1>Cari Hesaplar</h1>
        {canCreate && (
          <Link className="button primary" to="/cari/yeni">
            + Yeni cari
          </Link>
        )}
      </div>

      <form className="filters card" onSubmit={submit}>
        <input
          placeholder="Kod, unvan, ad soyad veya VKN/TCKN"
          value={filters.q}
          onChange={(e) => setFilters({ ...filters, q: e.target.value })}
        />
        <select value={filters.role} onChange={(e) => setFilters({ ...filters, role: e.target.value })}>
          <option value="">Tüm türler</option>
          <option value="CUSTOMER">Müşteriler</option>
          <option value="SUPPLIER">Tedarikçiler</option>
        </select>
        <select value={filters.active} onChange={(e) => setFilters({ ...filters, active: e.target.value })}>
          <option value="true">Aktif</option>
          <option value="false">Pasif</option>
          <option value="">Tümü</option>
        </select>
        <button type="submit">Ara</button>
      </form>

      <section className="card">
        <DataState {...result}>
          {result.data && result.data.items.length === 0 ? (
            <p className="muted">Kayıt bulunamadı.</p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Kod</th>
                  <th>Unvan / Ad Soyad</th>
                  <th>Tür</th>
                  <th>Kişi</th>
                  <th>VKN/TCKN</th>
                  <th>e-Fatura</th>
                </tr>
              </thead>
              <tbody>
                {result.data?.items.map((p) => (
                  <tr key={p.id} className={p.active ? '' : 'inactive'}>
                    <td>
                      <Link to={`/cari/${p.id}`}>{p.code}</Link>
                    </td>
                    <td>{p.displayName}</td>
                    <td>{PARTY_ROLES[p.partyRole]}</td>
                    <td>{LEGAL_TYPES[p.legalType]}</td>
                    <td>{p.taxId}</td>
                    <td>{p.eInvoiceRegistered ? 'Mükellef' : '—'}</td>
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
