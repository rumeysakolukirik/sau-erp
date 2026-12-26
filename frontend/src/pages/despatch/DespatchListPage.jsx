import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Pager from '../../components/Pager.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { DESPATCH_DIRECTIONS, DESPATCH_STATUSES, formatDate } from '../../utils/format.js';

export default function DespatchListPage() {
  const { hasRole } = useAuth();
  const [filters, setFilters] = useState({ direction: '', status: '' });
  const [page, setPage] = useState(0);
  const params = { page, size: 20 };
  if (filters.direction) params.direction = filters.direction;
  if (filters.status) params.status = filters.status;
  const result = useApi((signal) => api.get('/despatches', params, { signal }), [page, filters.direction, filters.status]);

  return (
    <>
      <div className="page-head">
        <h1>İrsaliyeler</h1>
        {(hasRole('DEPO') || hasRole('SATIS')) && (
          <Link className="button primary" to="/irsaliyeler/yeni">
            + Yeni irsaliye
          </Link>
        )}
      </div>
      <div className="filters card">
        <select value={filters.direction} onChange={(e) => { setPage(0); setFilters({ ...filters, direction: e.target.value }); }}>
          <option value="">Tüm yönler</option>
          <option value="OUT">Satış (çıkış)</option>
          <option value="IN">Alış (giriş)</option>
        </select>
        <select value={filters.status} onChange={(e) => { setPage(0); setFilters({ ...filters, status: e.target.value }); }}>
          <option value="">Tüm durumlar</option>
          {Object.entries(DESPATCH_STATUSES).map(([k, v]) => (
            <option key={k} value={k}>
              {v}
            </option>
          ))}
        </select>
      </div>
      <section className="card">
        <DataState {...result}>
          <table>
            <thead>
              <tr>
                <th>No</th>
                <th>Tarih</th>
                <th>Yön</th>
                <th>Cari</th>
                <th>Depo</th>
                <th className="num">Kalem</th>
                <th>Durum</th>
              </tr>
            </thead>
            <tbody>
              {result.data?.items.map((d) => (
                <tr key={d.id} className={d.status === 'CANCELLED' ? 'inactive' : ''}>
                  <td>
                    <Link to={`/irsaliyeler/${d.id}`}>{d.status === 'DRAFT' && d.direction === 'OUT' ? 'Taslak' : d.despatchNo}</Link>
                  </td>
                  <td>{formatDate(d.despatchDate)}</td>
                  <td>{DESPATCH_DIRECTIONS[d.direction]}</td>
                  <td>
                    {d.partyCode} · {d.partyName}
                  </td>
                  <td>{d.warehouseCode}</td>
                  <td className="num">{d.lineCount}</td>
                  <td>
                    <span className={`badge status-${d.status.toLowerCase()}`}>{DESPATCH_STATUSES[d.status]}</span>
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
