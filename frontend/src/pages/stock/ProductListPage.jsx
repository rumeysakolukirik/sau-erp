import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Pager from '../../components/Pager.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatAmount, formatUnit, PRODUCT_TYPES } from '../../utils/format.js';

export default function ProductListPage() {
  const { hasRole } = useAuth();
  const [filters, setFilters] = useState({ q: '', type: '', active: 'true' });
  const [query, setQuery] = useState(filters);
  const [page, setPage] = useState(0);
  const params = { page, size: 20 };
  if (query.q) params.q = query.q;
  if (query.type) params.type = query.type;
  if (query.active) params.active = query.active;
  const result = useApi((signal) => api.get('/products', params, { signal }), [page, query.q, query.type, query.active]);

  return (
    <>
      <div className="page-head">
        <h1>Ürünler ve Hizmetler</h1>
        {(hasRole('DEPO') || hasRole('YONETICI')) && (
          <Link className="button primary" to="/stok/urunler/yeni">
            + Yeni ürün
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
        <input placeholder="Kod, ad veya barkod" value={filters.q} onChange={(e) => setFilters({ ...filters, q: e.target.value })} />
        <select value={filters.type} onChange={(e) => setFilters({ ...filters, type: e.target.value })}>
          <option value="">Mal + hizmet</option>
          <option value="GOODS">Mal</option>
          <option value="SERVICE">Hizmet</option>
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
          <table>
            <thead>
              <tr>
                <th>Kod</th>
                <th>Ad</th>
                <th>Tür</th>
                <th>Birim</th>
                <th>Barkod</th>
                <th className="num">Satış fiyatı</th>
                <th>Stok takibi</th>
              </tr>
            </thead>
            <tbody>
              {result.data?.items.map((p) => (
                <tr key={p.id} className={p.active ? '' : 'inactive'}>
                  <td>
                    <Link to={`/stok/urunler/${p.id}`}>{p.code}</Link>
                  </td>
                  <td>{p.name}</td>
                  <td>{PRODUCT_TYPES[p.productType]}</td>
                  <td>{formatUnit(p.unitCode)}</td>
                  <td>{p.barcode ?? '—'}</td>
                  <td className="num">
                    {formatAmount(p.salesPrice, p.currencyCode)}
                  </td>
                  <td>{p.trackStock ? 'Evet' : 'Hayır'}</td>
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
