import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import WhyLink from '../../components/WhyLink.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatUnit, formatQty } from '../../utils/format.js';

export default function StockStatusPage() {
  const warehouses = useApi(() => api.get('/warehouses'));
  const [warehouseId, setWarehouseId] = useState('');
  const balances = useApi((signal) => api.get('/stock/balances', warehouseId ? { warehouseId } : undefined, { signal }), [warehouseId]);
  const belowMin = useApi(() => api.get('/stock/below-minimum'));

  return (
    <>
      <h1>Stok Durumu</h1>
      <section className="card">
        <h2>Minimum stok altındaki ürünler</h2>
        <DataState {...belowMin}>
          {belowMin.data?.length === 0 ? (
            <p className="muted">Minimum stok altında ürün yok.</p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Ürün</th>
                  <th className="num">Toplam stok</th>
                  <th className="num">Minimum</th>
                </tr>
              </thead>
              <tbody>
                {belowMin.data?.map((r) => (
                  <tr key={r.productId}>
                    <td>
                      <Link to={`/stok/urunler/${r.productId}`}>{r.productCode}</Link> · {r.productName}
                    </td>
                    <td className="num debt">
                      {formatQty(r.totalQuantity)} {formatUnit(r.unitCode)}
                    </td>
                    <td className="num">{formatQty(r.minStock)} {formatUnit(r.unitCode)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </DataState>
      </section>
      <section className="card">
        <div className="page-head">
          <h2>Depo bazında anlık stok</h2>
          <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
            <option value="">Tüm depolar</option>
            {warehouses.data?.map((w) => (
              <option key={w.id} value={w.id}>
                {w.code} · {w.name}
              </option>
            ))}
          </select>
        </div>
        <DataState {...balances}>
          {balances.data?.length === 0 && <p className="empty">Bu depoda stok yok. Mal, gelen fatura veya alış irsaliyesi kaydedilince burada görünür.</p>}
          {balances.data?.length > 0 && <table>
            <thead>
              <tr>
                <th>Ürün</th>
                <th>Depo / şube</th>
                <th className="num">Miktar</th>
              </tr>
            </thead>
            <tbody>
              {balances.data?.map((b) => (
                <tr key={`${b.productId}-${b.warehouseId}`}>
                  <td>
                    <Link to={`/stok/urunler/${b.productId}`}>{b.productCode}</Link> · {b.productName}
                  </td>
                  <td>{b.warehouseName}</td>
                  <td className={`num ${Number(b.quantity) < 0 ? 'debt' : ''}`}>
                    {formatQty(b.quantity)} {formatUnit(b.unitCode)}{' '}
                    <WhyLink to={`/iz/stok/${b.productId}?warehouseId=${b.warehouseId}`} what={`${b.productCode} ${b.warehouseName}`} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>}
        </DataState>
      </section>
    </>
  );
}
