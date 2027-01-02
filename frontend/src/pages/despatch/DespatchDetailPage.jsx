import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatUnit, DESPATCH_DIRECTIONS, DESPATCH_PURPOSES, DESPATCH_STATUSES, fieldErrors, formatDate, formatQty } from '../../utils/format.js';
import { toast } from '../../utils/toast.js';

export default function DespatchDetailPage() {
  const { id } = useParams();
  const { hasRole } = useAuth();
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState(null);
  const despatch = useApi(() => api.get(`/despatches/${id}`), [id, reload]);
  const d = despatch.data;
  const isDepo = hasRole('DEPO');
  const navigate = useNavigate();
  const canInvoice = d && d.direction === 'OUT' && d.status === 'APPROVED' && (hasRole('SATIS') || hasRole('MUHASEBE'));

  const toInvoice = async (exchangeRate) => {
    setMessage(null);
    try {
      const inv = await api.post('/invoices/from-despatches', { despatchIds: [Number(id)], exchangeRate });
      toast('İrsaliyeden fatura taslağı açıldı');
      navigate(`/faturalar/${inv.id}`);
    } catch (err) {
      // Dövizli cari ve TCMB kuru yok: kur sorulur, yazılan kurla bir kez daha denenir
      if (exchangeRate === undefined && fieldErrors(err).exchangeRate) {
        const typed = window.prompt('Bu cari dövizle çalışıyor ve bugün için TCMB kuru yok. Kuru yazın (1 birim kaç TL):');
        const rate = Number((typed ?? '').replace(',', '.'));
        if (rate > 0) return toInvoice(rate);
      }
      setMessage(err.message);
    }
  };
  const canEdit = d && d.status === 'DRAFT' && (isDepo || (hasRole('SATIS') && d.direction === 'OUT'));

  const run = async (action, confirmText) => {
    if (confirmText && !window.confirm(confirmText)) return;
    setMessage(null);
    try {
      await api.post(`/despatches/${id}/${action}`);
      toast(action === 'approve' ? 'İrsaliye onaylandı, stok güncellendi' : 'İrsaliye iptal edildi');
      setReload((r) => r + 1);
    } catch (err) {
      setMessage(err.message);
    }
  };

  return (
    <DataState {...despatch}>
      {d && (
        <>
          <div className="page-head">
            <h1>
              {d.status === 'DRAFT' && d.direction === 'OUT' ? 'Satış irsaliyesi (taslak)' : `İrsaliye ${d.despatchNo}`}{' '}
              <span className={`badge status-${d.status.toLowerCase()}`}>{DESPATCH_STATUSES[d.status]}</span>
            </h1>
            <div className="actions">
              <Link className="button" to="/irsaliyeler">
                ‹ Liste
              </Link>
              {canEdit && (
                <Link className="button" to={`/irsaliyeler/${id}/duzenle`}>
                  Düzenle
                </Link>
              )}
              {canInvoice && (
                <button type="button" className="primary" onClick={() => toInvoice()}>
                  Faturaya aktar
                </button>
              )}
              {isDepo && d.status === 'DRAFT' && (
                <button type="button" className="primary" onClick={() => run('approve', 'İrsaliye onaylanacak ve stok hareketleri oluşacak. Devam edilsin mi?')}>
                  Onayla
                </button>
              )}
              {isDepo && (d.status === 'DRAFT' || d.status === 'APPROVED') && (
                <button
                  type="button"
                  onClick={() => run('cancel', d.status === 'APPROVED' ? 'Onaylı irsaliye iptal edilecek; stok hareketleri ters kayıtla geri alınacak. Devam edilsin mi?' : 'Taslak iptal edilsin mi?')}
                >
                  İptal et
                </button>
              )}
            </div>
          </div>
          {message && <div className="alert">{message}</div>}
          <section className="card">
            <dl className="dl">
              <dt>Yön</dt>
              <dd>{DESPATCH_DIRECTIONS[d.direction]}{d.purpose !== 'SALE' && ` · ${DESPATCH_PURPOSES[d.purpose]}, fatura beklenmez`}</dd>
              <dt>Cari</dt>
              <dd>
                <Link to={`/cari/${d.partyId}`}>{d.partyCode}</Link> · {d.partyName}
              </dd>
              <dt>Depo</dt>
              <dd>
                {d.warehouseCode} · {d.warehouseName}
              </dd>
              <dt>Tarih</dt>
              <dd>{formatDate(d.despatchDate)}</dd>
              <dt>Açıklama</dt>
              <dd>{d.description ?? '—'}</dd>
            </dl>
          </section>
          <section className="card">
            <table>
              <thead>
                <tr>
                  <th>#</th>
                  <th>Ürün</th>
                  <th className="num">Miktar</th>
                  <th className="num">Faturalanan</th>
                  <th>Stok</th>
                </tr>
              </thead>
              <tbody>
                {d.lines.map((l) => (
                  <tr key={l.id}>
                    <td>{l.lineNo}</td>
                    <td>
                      <Link to={`/stok/urunler/${l.productId}`}>{l.productCode}</Link> · {l.productName}
                      {l.lotNo && <div className="muted"><small>Parti {l.lotNo} · {formatDate(l.expiryDate)}{l.lotReason && ` · ${l.lotReason}`}</small></div>}
                    </td>
                    <td className="num">
                      {formatQty(l.quantity)} {formatUnit(l.unitCode)}
                    </td>
                    <td className="num">{formatQty(l.invoicedQuantity)}</td>
                    <td>{l.movesStock ? 'Etkiler' : 'Etkilemez (hizmet)'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </section>
        </>
      )}
    </DataState>
  );
}
