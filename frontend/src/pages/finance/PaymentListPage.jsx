import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Pager from '../../components/Pager.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatAmount, formatDate, formatMoney, PAYMENT_DIRECTIONS, PAYMENT_METHODS } from '../../utils/format.js';

export default function PaymentListPage() {
  const { hasRole } = useAuth();
  const [direction, setDirection] = useState('');
  const [page, setPage] = useState(0);
  const params = { page, size: 20 };
  if (direction) params.direction = direction;
  const result = useApi((signal) => api.get('/payments', params, { signal }), [page, direction]);

  return (
    <>
      <div className="page-head">
        <h1>Tahsilat ve Ödemeler</h1>
        {hasRole('MUHASEBE') && (
          <div className="actions">
            <Link className="button primary" to="/finans/fisler/yeni?direction=COLLECTION">
              + Tahsilat
            </Link>
            <Link className="button" to="/finans/fisler/yeni?direction=PAYMENT">
              + Ödeme
            </Link>
          </div>
        )}
      </div>
      <div className="filters card">
        <select value={direction} onChange={(e) => { setPage(0); setDirection(e.target.value); }}>
          <option value="">Tahsilat + ödeme</option>
          <option value="COLLECTION">Tahsilat</option>
          <option value="PAYMENT">Ödeme</option>
        </select>
      </div>
      <section className="card">
        <DataState {...result}>
          <table>
            <thead>
              <tr>
                <th>No</th>
                <th>Tarih</th>
                <th>Tür</th>
                <th>Yöntem</th>
                <th>Cari</th>
                <th className="num">Tutar</th>
                <th className="num">Kapanmamış</th>
              </tr>
            </thead>
            <tbody>
              {result.data?.items.map((p) => (
                <tr key={p.id} className={p.status === 'CANCELLED' ? 'inactive' : ''}>
                  <td>
                    <Link to={`/finans/fisler/${p.id}`}>{p.paymentNo}</Link>
                    {p.status === 'CANCELLED' && <span className="badge muted-badge">İptal</span>}
                  </td>
                  <td>{formatDate(p.paymentDate)}</td>
                  <td>{PAYMENT_DIRECTIONS[p.direction]}</td>
                  <td>{PAYMENT_METHODS[p.method]}</td>
                  <td>
                    {p.partyCode} · {p.partyName}
                  </td>
                  <td className="num">
                    {formatAmount(p.amount, p.currencyCode)}
                  </td>
                  <td className="num">{Number(p.unallocatedAmount) ? formatMoney(p.unallocatedAmount) : '—'}</td>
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
