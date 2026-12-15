import { NavLink, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../context/AuthContext.jsx';
import Icon from './Icon.jsx';
import { breadcrumb, visibleMenu } from './menu.js';

const ROLE_LABELS = { YONETICI: 'Yönetici', MUHASEBE: 'Muhasebe', SATIS: 'Satış', DEPO: 'Depo' };

function initials(name = '') {
  return name.split(/\s+/).filter(Boolean).slice(0, 2).map((p) => p[0].toLocaleUpperCase('tr-TR')).join('');
}

export default function Layout() {
  const { user, hasRole, logout } = useAuth();
  const { pathname } = useLocation();
  const groups = visibleMenu(hasRole);
  const crumbs = breadcrumb(pathname);

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true">S</span>
          <span>
            <b>SAÜ ERP</b>
            <small>Ticari Yönetim</small>
          </span>
        </div>
        <nav aria-label="Ana menü">
          {groups.map((g) => (
            <div key={g.title ?? 'genel'} className="nav-group">
              {g.title && <div className="nav-title">{g.title}</div>}
              {g.items.map((m) => (
                <NavLink key={m.to} to={m.to} end={m.end} className="nav-link">
                  <Icon name={m.icon} />
                  <span>{m.label}</span>
                </NavLink>
              ))}
            </div>
          ))}
        </nav>
        <div className="sidebar-foot">SAÜ 2026–2027</div>
      </aside>
      <div className="main">
        <header className="topbar">
          <nav className="crumbs" aria-label="Bulunduğunuz yer">
            <span>SAÜ ERP</span>
            {crumbs.map((c) => (
              <span key={c} className="crumb">
                <Icon name="chevron" size={14} />
                {c}
              </span>
            ))}
          </nav>
          <div className="user">
            <span className="avatar" aria-hidden="true">{initials(user.fullName)}</span>
            <span className="user-name">
              {user.fullName}
              <small>{user.roles.filter((r) => ROLE_LABELS[r]).map((r) => ROLE_LABELS[r]).join(' · ')}</small>
            </span>
            <button type="button" className="ghost" onClick={logout} title="Çıkış">
              <Icon name="logout" size={16} />
              <span>Çıkış</span>
            </button>
          </div>
        </header>
        <main className="content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
