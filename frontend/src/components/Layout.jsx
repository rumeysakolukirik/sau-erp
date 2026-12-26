import { Suspense, useCallback, useEffect, useMemo, useState } from 'react';
import { NavLink, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../context/AuthContext.jsx';
import { useTheme } from '../hooks/useTheme.js';
import CommandPalette from './CommandPalette.jsx';
import ErrorBoundary from './ErrorBoundary.jsx';
import Icon from './Icon.jsx';
import Skeleton from './Skeleton.jsx';
import Toasts from './Toasts.jsx';
import { breadcrumb, visibleMenu } from './menu.js';
import { ROLE_LABELS } from '../utils/format.js';

function initials(name = '') {
  return name.split(/\s+/).filter(Boolean).slice(0, 2).map((p) => p[0].toLocaleUpperCase('tr-TR')).join('');
}

export default function Layout() {
  const { user, hasRole, logout } = useAuth();
  const { pathname } = useLocation();
  const groups = useMemo(() => visibleMenu(hasRole, Boolean(user.warehouseId)), [hasRole, user.warehouseId]);
  const crumbs = breadcrumb(pathname);
  const { theme, toggle } = useTheme();
  const [paletteOpen, setPaletteOpen] = useState(false);
  const closePalette = useCallback(() => setPaletteOpen(false), []);

  useEffect(() => {
    const onKeyDown = (e) => {
      if (!(e.ctrlKey || e.metaKey) || e.altKey || e.shiftKey || e.key.toLowerCase() !== 'k') return;
      e.preventDefault(); // tarayıcının adres çubuğu araması açılmasın
      setPaletteOpen((open) => !open);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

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
          <button type="button" className="palette-open" onClick={() => setPaletteOpen(true)}>
            <Icon name="search" size={16} />
            <span>Ara</span>
            <kbd>Ctrl K</kbd>
          </button>
          <div className="user">
            <button type="button" className="ghost" onClick={toggle} title={theme === 'dark' ? 'Açık temaya geç' : 'Koyu temaya geç'}
              aria-label={theme === 'dark' ? 'Açık temaya geç' : 'Koyu temaya geç'}>
              <Icon name={theme === 'dark' ? 'sun' : 'moon'} size={16} />
            </button>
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
          <ErrorBoundary key={pathname}>
            <Suspense fallback={<Skeleton title rows={6} />}>
              <Outlet />
            </Suspense>
          </ErrorBoundary>
        </main>
      </div>
      {paletteOpen && <CommandPalette groups={groups} onClose={closePalette} />}
      <Toasts />
    </div>
  );
}
