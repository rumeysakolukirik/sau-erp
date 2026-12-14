import { NavLink, Outlet } from 'react-router-dom';
import { useAuth } from '../context/AuthContext.jsx';

// Menü öğeleri rol bazlı gösterilir. Henüz yapılmamış modüller pasif görünür.
const MENU = [
  { to: '/', label: 'Ana Sayfa', end: true },
  { to: '/cari', label: 'Cari Hesaplar' },
  { to: '/stok/urunler', label: 'Ürünler' },
  { to: '/stok/durum', label: 'Stok Durumu' },
  { to: '/stok/islemler', label: 'Stok İşlemleri', roles: ['DEPO'] },
  { to: '/irsaliyeler', label: 'İrsaliyeler' },
  { to: '/stok/depolar', label: 'Depolar' },
  { to: '/faturalar', label: 'Satış Faturaları', roles: ['MUHASEBE', 'SATIS', 'YONETICI'] },
  { to: '/gelen-kutusu', label: 'Gelen Faturalar', roles: ['MUHASEBE', 'YONETICI', 'DEPO'] },
  { to: '/finans/fisler', label: 'Tahsilat / Ödeme', roles: ['MUHASEBE', 'YONETICI', 'SATIS'] },
  { to: '/finans/hesaplar', label: 'Kasa ve Banka', roles: ['MUHASEBE', 'YONETICI'] },
  { to: '/finans/cekler', label: 'Çek ve Senet', roles: ['MUHASEBE', 'YONETICI'] },
  { to: '/finans/yaslandirma', label: 'Yaşlandırma', roles: ['MUHASEBE', 'YONETICI'] },
  { to: '/raporlar', label: 'Raporlar', roles: ['MUHASEBE', 'YONETICI', 'SATIS'] },
  { to: '/veri-gecisi', label: 'Veri Geçişi', roles: ['MUHASEBE', 'YONETICI'] },
  { to: '/tanimlar', label: 'Tanımlar' },
];

export default function Layout() {
  const { user, hasRole, logout } = useAuth();
  const visible = MENU.filter((m) => !m.roles || m.roles.some(hasRole));

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">ERP</div>
        <nav>
          {visible.map((m) =>
            m.disabled ? (
              <span key={m.to} className="nav-link disabled" title="Sonraki sprintlerde">
                {m.label}
              </span>
            ) : (
              <NavLink key={m.to} to={m.to} end={m.end} className="nav-link">
                {m.label}
              </NavLink>
            ),
          )}
        </nav>
      </aside>
      <div className="main">
        <header className="topbar">
          <span className="user">
            {user.fullName}
            {user.roles.map((r) => (
              <span key={r} className="badge">
                {r}
              </span>
            ))}
          </span>
          <button type="button" className="link-button" onClick={logout}>
            Çıkış
          </button>
        </header>
        <main className="content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
