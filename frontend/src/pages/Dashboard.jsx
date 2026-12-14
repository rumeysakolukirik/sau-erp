import { Link } from 'react-router-dom';
import { api } from '../api/client.js';
import DataState from '../components/DataState.jsx';
import { useAuth } from '../context/AuthContext.jsx';
import { useApi } from '../hooks/useApi.js';
import { formatMoney } from '../utils/format.js';

const MONTHS = ['Oca', 'Şub', 'Mar', 'Nis', 'May', 'Haz', 'Tem', 'Ağu', 'Eyl', 'Eki', 'Kas', 'Ara'];

function Kpi({ label, value, to, tone }) {
  const body = (
    <>
      <small>{label}</small>
      <strong>{value}</strong>
    </>
  );
  return to ? <Link to={to} className={`kpi ${tone ?? ''}`}>{body}</Link> : <div className={`kpi ${tone ?? ''}`}>{body}</div>;
}

/** Son 6 ayın satış (matrah) ve tahsilat çubukları; ölçek en büyük değere göre. */
function MonthlyBars({ months }) {
  const max = Math.max(1, ...months.flatMap((m) => [Number(m.sales), Number(m.collections)]));
  return (
    <>
      <div className="legend">
        <span><i className="sales" style={{ background: 'var(--accent)' }} />Satış (KDV hariç)</span>
        <span><i style={{ background: '#6aa680' }} />Tahsilat</span>
      </div>
      <div className="bars" role="img" aria-label="Son 6 ay satış ve tahsilat">
        {months.map((m) => (
          <div key={m.month} className="month">
            <div className="pair">
              <div className="bar sales" style={{ height: `${(Number(m.sales) / max) * 100}%` }} title={`Satış: ${formatMoney(m.sales)} TL`} />
              <div className="bar coll" style={{ height: `${(Number(m.collections) / max) * 100}%` }} title={`Tahsilat: ${formatMoney(m.collections)} TL`} />
            </div>
            <label>{MONTHS[Number(m.month.slice(5)) - 1]} {m.month.slice(2, 4)}</label>
          </div>
        ))}
      </div>
    </>
  );
}

/** Yönetici panosu (RAP-14). Depo rolü için yalnızca kısa yönlendirme gösterilir. */
export default function Dashboard() {
  const { user, hasRole } = useAuth();
  const allowed = ['MUHASEBE', 'YONETICI', 'SATIS'].some(hasRole);
  const d = useApi(() => (allowed ? api.get('/reports/dashboard') : Promise.resolve(null)), [allowed]);

  if (!allowed) {
    return (
      <>
        <h1>Hoş geldiniz, {user.fullName}</h1>
        <div className="kpis">
          <Kpi label="Stok durumu" value="Görüntüle →" to="/stok/durum" />
          <Kpi label="İrsaliyeler" value="Görüntüle →" to="/irsaliyeler" />
          <Kpi label="Gelen faturalar" value="Görüntüle →" to="/gelen-kutusu" />
        </div>
      </>
    );
  }
  const v = d.data;
  return (
    <>
      <h1>Yönetici Panosu</h1>
      <DataState {...d}>
        {v && (
          <>
            <div className="kpis">
              <Kpi label="Bu ay satış (KDV hariç)" value={`${formatMoney(v.salesThisMonth)} ₺`} to="/raporlar" />
              <Kpi label="Bu ay tahsilat" value={`${formatMoney(v.collectionsThisMonth)} ₺`} to="/finans/fisler" />
              <Kpi label="Açık alacak" value={`${formatMoney(v.openReceivables)} ₺`} to="/finans/yaslandirma" />
              <Kpi label="Vadesi geçmiş alacak" value={`${formatMoney(v.overdueReceivables)} ₺`}
                tone={Number(v.overdueReceivables) > 0 ? 'bad' : ''} to="/finans/yaslandirma" />
              <Kpi label="Açık borç (tedarikçi)" value={`${formatMoney(v.openPayables)} ₺`} />
              <Kpi label="Kasa + banka (TL)" value={`${formatMoney(v.cashAndBank)} ₺`} to="/finans/hesaplar" />
            </div>
            <div className="kpis">
              <Kpi label="Yönetici onayı bekleyen" value={v.pendingApprovals} tone={v.pendingApprovals ? 'warn' : ''} to="/gelen-kutusu" />
              <Kpi label="Açık gelen fatura" value={v.openInbox} to="/gelen-kutusu" />
              <Kpi label="Taslak satış faturası" value={v.draftInvoices} to="/faturalar" />
              <Kpi label="e-Fatura gönderim hatası" value={v.einvoiceErrors} tone={v.einvoiceErrors ? 'bad' : ''} to="/raporlar" />
              <Kpi label="Minimum altı ürün" value={v.belowMinimumProducts} tone={v.belowMinimumProducts ? 'warn' : ''} to="/stok/durum" />
            </div>
            <section className="card">
              <h2>Son 6 ay</h2>
              <MonthlyBars months={v.salesByMonth} />
            </section>
          </>
        )}
      </DataState>
    </>
  );
}
