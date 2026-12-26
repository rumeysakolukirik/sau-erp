import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatAmount, formatDate, formatMoney, formatQty, PAYMENT_DIRECTIONS, PAYMENT_METHODS } from '../../utils/format.js';
import ExchangeDifferences from './ExchangeDifferences.jsx';
import OpenInvoicesTable from './OpenInvoicesTable.jsx';

export default function PaymentDetailPage() {
  const { id } = useParams();
  const { hasRole } = useAuth();
  const canEdit = hasRole('MUHASEBE');
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState(null);
  const [amounts, setAmounts] = useState({});
  const payment = useApi(() => api.get(`/payments/${id}`), [id, reload]);
  const p = payment.data;
  const open = useApi((signal) => (p && Number(p.unallocatedAmount) > 0 && p.status === 'POSTED'
    ? api.get(`/parties/${p.partyId}/open-invoices`, { direction: p.direction }, { signal }) : Promise.resolve([])), [p?.id, p?.unallocatedAmount, p?.status]);

  const act = async (fn) => {
    setMessage(null);
    try {
      await fn();
      setAmounts({});
      setReload((r) => r + 1);
    } catch (err) {
      setMessage([err.message, ...(err.details ?? []).map((d) => d.message)].join(' · '));
    }
  };

  return (
    <DataState {...payment}>
      {p && (
        <>
          <div className="page-head">
            <h1>
              {PAYMENT_DIRECTIONS[p.direction]} {p.paymentNo}{' '}
              {p.status === 'CANCELLED' && <span className="badge muted-badge">İptal</span>}
              {p.advance && <span className="badge">Avans</span>}
            </h1>
            <div className="actions">
              <Link className="button" to="/finans/fisler">‹ Liste</Link>
              {canEdit && p.status === 'POSTED' && p.direction === 'COLLECTION' && (p.advance || Number(p.unallocatedAmount) > 0) && (
                <button type="button" onClick={() => act(() => api.put(`/payments/${id}/advance?value=${!p.advance}`))}>
                  {p.advance ? 'Avans işaretini kaldır' : 'Avans olarak işaretle'}
                </button>
              )}
              {canEdit && p.status === 'POSTED' && (
                <button type="button" onClick={() => {
                  const reason = window.prompt('İptal gerekçesi');
                  if (reason !== null) act(() => api.post(`/payments/${id}/cancel?reason=${encodeURIComponent(reason)}`));
                }}>
                  İptal et
                </button>
              )}
            </div>
          </div>
          {message && <div className="alert">{message}</div>}
          <section className="card">
            <dl className="dl">
              <dt>Cari</dt>
              <dd><Link to={`/cari/${p.partyId}`}>{p.partyCode}</Link> · {p.partyName}</dd>
              <dt>Tarih / yöntem</dt>
              <dd>{formatDate(p.paymentDate)} · {PAYMENT_METHODS[p.method]}</dd>
              <dt>Tutar</dt>
              <dd><b>{formatAmount(p.amount, p.currencyCode)}</b>{p.currencyCode !== 'TRY' && <span className="muted"> · kur {formatQty(p.exchangeRate)}</span>}</dd>
              {p.accountCode && (<><dt>Hesap</dt><dd><Link to={`/finans/hesaplar/${p.accountId}`}>{p.accountCode}</Link></dd></>)}
              {p.chequeId && (<><dt>Çek/senet</dt><dd><Link to="/finans/cekler">{p.chequeSerialNo}</Link></dd></>)}
              <dt>Kapanan / kalan</dt>
              <dd>{formatMoney(p.allocatedAmount)} / {formatMoney(p.unallocatedAmount)}</dd>
              {p.description && (<><dt>Açıklama</dt><dd>{p.description}</dd></>)}
            </dl>
          </section>
          <section className="card">
            <h2>Kapanan faturalar</h2>
            {p.allocations.length === 0 ? <p className="muted">Kapama yok.</p> : (
              <table>
                <tbody>
                  {p.allocations.map((a) => (
                    <tr key={a.id}>
                      <td>{a.invoiceNo}</td>
                      <td className="num">{formatMoney(a.amount)}</td>
                      <td className="num">
                        {canEdit && p.status === 'POSTED' && (
                          <button type="button" className="link-button danger"
                            onClick={() => act(() => api.delete(`/payments/${id}/allocations/${a.id}`))}>
                            Kaldır
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>
          {p.exchangeDifferences.length > 0 && (
            <ExchangeDifferences rows={p.exchangeDifferences} currency={p.currencyCode} canDecide={canEdit}
              onDecide={(differenceId, body) => act(() => api.post(`/payments/${id}/exchange-differences/${differenceId}/decision`, body))} />
          )}
          {canEdit && p.status === 'POSTED' && Number(p.unallocatedAmount) > 0 && (
            <section className="card">
              <div className="page-head">
                <h2>Kalan {formatMoney(p.unallocatedAmount)} tutarı kapat</h2>
                <div className="actions">
                  <button type="button" onClick={() => act(() => api.post(`/payments/${id}/allocations`, { auto: true }))}>
                    Otomatik (en eski vade)
                  </button>
                  <button type="button" className="primary" onClick={() => act(() => api.post(`/payments/${id}/allocations`, {
                    allocations: Object.entries(amounts).filter(([, v]) => Number(v) > 0)
                      .map(([invoiceId, v]) => ({ invoiceId: Number(invoiceId), amount: Number(v) })),
                  }))}>
                    Seçilenleri kapat
                  </button>
                </div>
              </div>
              <OpenInvoicesTable rows={open.data} amounts={amounts} onChange={setAmounts} />
            </section>
          )}
        </>
      )}
    </DataState>
  );
}
