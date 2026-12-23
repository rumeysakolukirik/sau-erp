import { Link } from 'react-router-dom';
import { api } from '../api/client.js';
import DataState from '../components/DataState.jsx';
import Icon from '../components/Icon.jsx';
import WorkItems from '../components/WorkItems.jsx';
import { useAuth } from '../context/AuthContext.jsx';
import { useApi } from '../hooks/useApi.js';
import { formatMoney } from '../utils/format.js';

const MONTHS = ['Oca', 'Şub', 'Mar', 'Nis', 'May', 'Haz', 'Tem', 'Ağu', 'Eyl', 'Eki', 'Kas', 'Ara'];
const tl = (v) => `${formatMoney(v)} ₺`;

function Kpi({ label, value, icon, to, tone, hint }) {
  const body = (
    <>
      <span className={`kpi-icon ${tone ?? ''}`}><Icon name={icon} size={20} /></span>
      <span className="kpi-body">
        <small>{label}</small>
        <strong>{value}</strong>
        {hint && <em>{hint}</em>}
      </span>
    </>
  );
  return to ? <Link to={to} className={`kpi ${tone ?? ''}`}>{body}</Link> : <div className={`kpi ${tone ?? ''}`}>{body}</div>;
}

/** Son 6 ayın satış (matrah) ve tahsilat çubukları; veri yoksa boş grafik yerine açıklama. */
function MonthlyBars({ months }) {
  const values = months.flatMap((m) => [Number(m.sales), Number(m.collections)]);
  const max = Math.max(...values);
  if (!(max > 0)) {
    return <p className="empty">Son 6 ayda onaylı satış faturası veya tahsilat yok. Fatura kesildikçe grafik dolacak.</p>;
  }
  return (
    <>
      <div className="legend">
        <span><i style={{ background: 'var(--accent)' }} />Satış (KDV hariç)</span>
        <span><i style={{ background: 'var(--success)' }} />Tahsilat</span>
      </div>
      <div className="bars" role="img" aria-label="Son 6 ay satış ve tahsilat">
        {months.map((m) => (
          <div key={m.month} className="month">
            <div className="pair">
              <div className="bar sales" style={{ height: `${(Number(m.sales) / max) * 100}%` }} title={`Satış: ${tl(m.sales)}`} />
              <div className="bar coll" style={{ height: `${(Number(m.collections) / max) * 100}%` }} title={`Tahsilat: ${tl(m.collections)}`} />
            </div>
            <label>{MONTHS[Number(m.month.slice(5)) - 1]} {m.month.slice(2, 4)}</label>
          </div>
        ))}
      </div>
    </>
  );
}

function Tasks({ v }) {
  const rows = [
    ['Yönetici onayı bekleyen gelen fatura', v.pendingApprovals, '/gelen-kutusu', 'warn'],
    ['Açık gelen fatura', v.openInbox, '/gelen-kutusu', ''],
    ['Taslak satış faturası', v.draftInvoices, '/faturalar', ''],
    ['e-Fatura gönderim hatası', v.einvoiceErrors, '/raporlar', 'bad'],
    ['Minimum stok altındaki ürün', v.belowMinimumProducts, '/stok/durum', 'warn'],
  ];
  const open = rows.filter((r) => r[1] > 0).length;
  return (
    <>
      <h2>Bekleyen işler {open === 0 && <span className="ok-text">· hepsi tamam</span>}</h2>
      <ul className="tasks">
        {rows.map(([label, count, to, tone]) => (
          <li key={label}>
            <Link to={to}>
              <span>{label}</span>
              <span className={`count count-${count > 0 ? tone || 'info' : 'zero'}`}>{count}</span>
            </Link>
          </li>
        ))}
      </ul>
    </>
  );
}

/** Yönetici panosu (RAP-14). Depo rolü için kısayollar gösterilir. */
export default function Dashboard() {
  const { user, hasRole } = useAuth();
  const allowed = ['MUHASEBE', 'YONETICI', 'SATIS'].some(hasRole);
  const d = useApi(() => (allowed ? api.get('/reports/dashboard') : Promise.resolve(null)), [allowed]);
  const first = user.fullName?.split(' ')[0] ?? '';

  if (!allowed) {
    return (
      <>
        <h1>Hoş geldiniz, {first}</h1>
        <WorkItems />
        <div className="kpis">
          <Kpi label="Stok durumu" value="Görüntüle" icon="chart" to="/stok/durum" />
          <Kpi label="Partiler ve SKT" value="Tarihi yaklaşanlar" icon="calendar" to="/stok/partiler" />
          {hasRole('DEPO') && <Kpi label="Stok işlemleri" value="Giriş / çıkış / transfer" icon="repeat" to="/stok/islemler" />}
          {hasRole('DEPO') && !user.warehouseId && <Kpi label="Gelen faturalar" value="Mal kabul" icon="inbox" to="/gelen-kutusu" />}
        </div>
      </>
    );
  }
  const v = d.data;
  return (
    <>
      <div className="page-head">
        <h1>Yönetici Panosu</h1>
        <span className="muted">Hoş geldiniz, {first} · {new Date().toLocaleDateString('tr-TR', { day: 'numeric', month: 'long', year: 'numeric' })}</span>
      </div>
      <WorkItems />
      <DataState {...d}>
        {v && (
          <div className="dash-body">
            <div className="kpis">
              <Kpi label="Bu ay satış (KDV hariç)" value={tl(v.salesThisMonth)} icon="trend" to="/raporlar" />
              <Kpi label="Bu ay tahsilat" value={tl(v.collectionsThisMonth)} icon="wallet" to="/finans/fisler" tone="good" />
              <Kpi label="Kasa + banka (TL)" value={tl(v.cashAndBank)} icon="bank" to="/finans/hesaplar" />
              <Kpi label="Açık alacak" value={tl(v.openReceivables)} icon="users" to="/finans/yaslandirma" />
              <Kpi label="Vadesi geçmiş alacak" value={tl(v.overdueReceivables)} icon="alert" to="/finans/yaslandirma"
                tone={Number(v.overdueReceivables) > 0 ? 'bad' : ''}
                hint={Number(v.openReceivables) > 0 ? `Açık alacak içindeki payı: %${Math.round((Number(v.overdueReceivables) / Number(v.openReceivables)) * 100)}` : undefined} />
              <Kpi label="Açık borç (tedarikçi)" value={tl(v.openPayables)} icon="coins" />
            </div>
            <div className="dash-grid">
              <section className="card">
                <h2>Son 6 ay</h2>
                <MonthlyBars months={v.salesByMonth} />
              </section>
              <section className="card">
                <Tasks v={v} />
              </section>
            </div>
          </div>
        )}
      </DataState>
    </>
  );
}
