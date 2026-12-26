import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { api, configureAuth } from '../api/client.js';
import { freshToken, initKeycloak, keycloak } from '../auth/keycloak.js';

const AuthContext = createContext(null);

/**
 * Uygulama açılırken Keycloak oturumunu başlatır, API istemcisine token sağlayıcıyı bağlar
 * ve kullanıcı/rol bilgisini backend'deki /api/v1/me uç noktasından alır.
 */
export function AuthProvider({ children }) {
  const [state, setState] = useState({ status: 'loading', user: null, error: null });

  const load = useCallback(async () => {
    setState({ status: 'loading', user: null, error: null });
    try {
      await initKeycloak();
      configureAuth({ getToken: freshToken, onUnauthorized: () => keycloak.login() });
      const user = await api.get('/me');
      setState({ status: 'ready', user, error: null });
    } catch (error) {
      setState({ status: 'error', user: null, error });
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const value = useMemo(
    () => ({
      user: state.user,
      hasRole: (role) => Boolean(state.user?.roles?.includes(role)),
      logout: () => keycloak.logout({ redirectUri: window.location.origin }),
    }),
    [state.user],
  );

  if (state.status === 'loading') {
    return <div className="center muted">Oturum açılıyor…</div>;
  }
  if (state.status === 'error') {
    return (
      <div className="center">
        <div className="alert">
          Oturum başlatılamadı: {state.error?.message ?? 'bilinmeyen hata'}
        </div>
        {/* Keycloak nesnesi yalnızca bir kez başlatılabilir; yeniden denemek için sayfa baştan yüklenir */}
        <button type="button" onClick={() => window.location.reload()}>
          Tekrar dene
        </button>
      </div>
    );
  }
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth, AuthProvider içinde kullanılmalı');
  return ctx;
}
