import { useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Pager from '../../components/Pager.jsx';
import WhyLink from '../../components/WhyLink.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatAmount, formatUnit, formatDate, formatMoney, formatQty, MOVEMENT_TYPES, PRODUCT_TYPES } from '../../utils/format.js';
import { backToList } from '../../utils/listUrl.js';

export default function ProductDetailPage() {
  const { id } = useParams();
  const location = useLocation();
  const { hasRole } = useAuth();
  const canEdit = hasRole('DEPO') || hasRole('YONETICI');
  const [reload, setReload] = useState(0);
  const [page, setPage] = useState(0);
  const [message, setMessage] = useState(null);
  const product = useApi(() => api.get(`/products/${id}`), [id, reload]);
  const movements = useApi((signal) => api.get('/stock/movements', { productId: id, page, size: 20 }, { signal }), [id, page, reload]);
  const seesCost = hasRole('MUHASEBE') || hasRole('YONETICI');
  const seesPurchasePrice = seesCost || hasRole('DEPO') || hasRole('BOLGE_MUDURU');
  const cost = useApi(() => (seesCost ? api.get(`/products/${id}/cost`) : Promise.resolve(null)), [id, seesCost, reload]);
  const p = product.data;

  const toggle = async () => {
    try {
      await api.post(`/products/${id}/${p.active ? 'deactivate' : 'activate'}`);
      setReload((r) => r + 1);
    } catch (err) {
      setMessage(err.message);
    }
  };

  return (
    <DataState {...product}>
      {p && (
        <>
          <div className="page-head">
            <h1>
              {p.code} · {p.name} {!p.active && <span className="badge muted-badge">Pasif</span>}
            </h1>
            <div className="actions">
              <Link className="button" to={backToList('/stok/urunler', location)}>
                ‹ Liste
              </Link>
              {canEdit && (
                <>
                  <button type="button" onClick={toggle}>
                    {p.active ? 'Pasife al' : 'Aktifleştir'}
                  </button>
                  <Link className="button primary" to={`/stok/urunler/${id}/duzenle`}>
                    Düzenle
                  </Link>
                </>
              )}
            </div>
          </div>
          {message && <div className="alert">{message}</div>}
          <div className="grid">
            <section className="card">
              <h2>Bilgiler</h2>
              <dl className="dl">
                <dt>Tür</dt>
                <dd>{PRODUCT_TYPES[p.productType]}</dd>
                <dt>Birim</dt>
                <dd>{p.unitName}</dd>
                <dt>KDV</dt>
                <dd>%{Number(p.vatRate)}</dd>
                <dt>Barkod</dt>
                <dd>{p.barcode ?? '—'}</dd>
                {seesPurchasePrice && (
                  <>
                    <dt>Alış fiyatı</dt>
                    <dd>{p.purchasePrice == null ? 'Tanımsız' : formatAmount(p.purchasePrice, p.currencyCode)}</dd>
                  </>
                )}
                <dt>Satış fiyatı</dt>
                <dd>{p.salesPrice == null ? 'Tanımsız' : formatAmount(p.salesPrice, p.currencyCode)}</dd>
              </dl>
            </section>
            <section className="card">
              <h2>Stok</h2>
              {!p.trackStock ? (
                <p className="muted">Bu ürün için stok takibi yapılmıyor.</p>
              ) : (
                <>
                  <dl className="dl">
                    <dt>Toplam</dt>
                    <dd className={p.belowMinimum ? 'debt' : ''}>
                      {formatQty(p.totalQuantity)} {formatUnit(p.unitCode)}
                      {p.belowMinimum && ' · MİNİMUMUN ALTINDA'}{' '}
                      <WhyLink to={`/iz/stok/${id}`} what="Toplam stok" />
                    </dd>
                    <dt>Minimum</dt>
                    <dd>{p.minStock == null ? 'Tanımsız' : `${formatQty(p.minStock)} ${formatUnit(p.unitCode)}`}</dd>
                    {cost.data && (
                      <>
                        <dt>Ortalama maliyet</dt>
                        <dd>{cost.data.averageCost === undefined ? 'Bilinmiyor' : <>{formatMoney(cost.data.averageCost)} ₺ <WhyLink to={`/iz/maliyet/${id}`} what="Ortalama maliyet" /></>}</dd>
                        <dt>Son alış</dt>
                        <dd>{cost.data.lastPurchasePrice === undefined ? '—' : `${formatMoney(cost.data.lastPurchasePrice)} ₺`}</dd>
                        <dt>Stok değeri</dt>
                        <dd>{cost.data.stockValue === undefined ? '—' : `${formatMoney(cost.data.stockValue)} ₺`}</dd>
                      </>
                    )}
                  </dl>
                  <table>
                    <tbody>
                      {p.stock.map((s) => (
                        <tr key={s.warehouseId}>
                          <td>
                            {s.warehouseCode} · {s.warehouseName}
                          </td>
                          <td className="num">{formatQty(s.quantity)} <WhyLink to={`/iz/stok/${id}?warehouseId=${s.warehouseId}`} what={s.warehouseName} /></td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </>
              )}
            </section>
          </div>
          {p.trackStock && (
            <section className="card">
              <h2>Hareket geçmişi</h2>
              <DataState {...movements}>
                <table>
                  <thead>
                    <tr>
                      <th>Tarih</th>
                      <th>Tür</th>
                      <th>Depo</th>
                      <th>Açıklama</th>
                      <th className="num">Miktar</th>
                    </tr>
                  </thead>
                  <tbody>
                    {movements.data?.items.map((m) => (
                      <tr key={m.id}>
                        <td>{formatDate(m.movementDate)}</td>
                        <td>{MOVEMENT_TYPES[m.movementType]}{m.lotNo && <div className="muted"><small>Parti {m.lotNo}</small></div>}</td>
                        <td>{m.warehouseCode}</td>
                        <td>{m.description}</td>
                        <td className={`num ${Number(m.quantity) < 0 ? 'debt' : ''}`}>{formatQty(m.quantity)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                {movements.data && <Pager {...movements.data} onChange={setPage} />}
              </DataState>
            </section>
          )}
        </>
      )}
    </DataState>
  );
}
