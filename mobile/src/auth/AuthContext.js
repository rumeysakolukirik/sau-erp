import * as AuthSession from 'expo-auth-session';
import * as SecureStore from 'expo-secure-store';
import * as WebBrowser from 'expo-web-browser';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { config, issuer } from '../config';
import { ApiError, createClient } from '../lib/apiCore';
import { createTokenGetter, sessionEnded, withTimeout } from '../lib/session';

WebBrowser.maybeCompleteAuthSession();

const REFRESH_KEY = 'erp.refreshToken';
const DISCOVERY_TIMEOUT_MS = 10000;
const AuthContext = createContext(null);

/**
 * Keycloak ile giriş (OIDC Authorization Code + PKCE). Giriş ve 2FA ekranı sistem tarayıcısında açılır;
 * şifre uygulamaya hiç girmez. Refresh token güvenli depoda (Keychain / Keystore) tutulur; access token
 * bellekte kalır ve süresi dolmadan yenilenir.
 */
export function AuthProvider({ children }) {
  const [discovery, setDiscovery] = useState(null);
  const [discoveryError, setDiscoveryError] = useState(false);
  const redirectUri = AuthSession.makeRedirectUri({ scheme: 'erp', path: 'auth' });
  const [request, response, promptAsync] = AuthSession.useAuthRequest(
    { clientId: config.clientId, redirectUri, scopes: ['openid', 'profile', 'email'], usePKCE: true },
    discovery,
  );
  const tokens = useRef(null);
  const [state, setState] = useState({ status: 'loading', user: null, error: null });

  // Kütüphanenin useAutoDiscovery kancası bir kez dener; sunucu o an kapalıysa uygulama "Bağlanıyor…"da kalırdı
  const connect = useCallback(async () => {
    setDiscoveryError(false);
    try {
      setDiscovery(await withTimeout(AuthSession.fetchDiscoveryAsync(issuer), DISCOVERY_TIMEOUT_MS));
    } catch {
      setDiscoveryError(true);
    }
  }, []);

  useEffect(() => {
    connect();
  }, [connect]);

  /** error verilirse giriş ekranında neden çıkış yapıldığı görünür. */
  const endSession = useCallback(async (error = null) => {
    const refreshToken = tokens.current?.refreshToken;
    tokens.current = null;
    await SecureStore.deleteItemAsync(REFRESH_KEY);
    setState({ status: 'signedOut', user: null, error });
    if (refreshToken && discovery?.endSessionEndpoint) {
      // Keycloak oturumunu da kapat (hata olursa önemli değil; yerel oturum zaten silindi)
      fetch(discovery.endSessionEndpoint, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: `client_id=${encodeURIComponent(config.clientId)}&refresh_token=${encodeURIComponent(refreshToken)}`,
      }).catch(() => {});
    }
  }, [discovery]);
  const signOut = useCallback(() => endSession(), [endSession]);

  const getToken = useMemo(() => createTokenGetter({
    current: () => tokens.current,
    refresh: async (t) => {
      tokens.current = await t.refreshAsync({ clientId: config.clientId }, discovery);
      if (tokens.current.refreshToken) await SecureStore.setItemAsync(REFRESH_KEY, tokens.current.refreshToken);
    },
    onSessionEnded: () => endSession(new ApiError({
      code: 'UNAUTHORIZED', status: 401, message: 'Oturumunuz sona erdi. Lütfen yeniden giriş yapın.',
    })),
  }), [discovery, endSession]);

  const api = useMemo(
    () => createClient({ baseUrl: config.apiUrl, getToken, onUnauthorized: endSession }),
    [getToken, endSession],
  );

  const loadUser = useCallback(async () => {
    try {
      const user = await api.get('/me');
      setState({ status: 'signedIn', user, error: null });
    } catch (error) {
      setState({ status: 'signedOut', user: null, error });
    }
  }, [api]);

  // Uygulama açılışı: kayıtlı refresh token ile sessiz giriş
  useEffect(() => {
    if (!discovery) return;
    (async () => {
      const refreshToken = await SecureStore.getItemAsync(REFRESH_KEY);
      if (!refreshToken) {
        setState((s) => (s.status === 'loading' ? { status: 'signedOut', user: null, error: null } : s));
        return;
      }
      try {
        tokens.current = await AuthSession.refreshAsync({ clientId: config.clientId, refreshToken }, discovery);
        if (tokens.current.refreshToken) await SecureStore.setItemAsync(REFRESH_KEY, tokens.current.refreshToken);
        await loadUser();
      } catch (error) {
        // Kayıtlı oturum yalnızca Keycloak reddederse silinir; ağ hatasında sonraki açılışta yeniden denenir
        const ended = sessionEnded(error);
        if (ended) await SecureStore.deleteItemAsync(REFRESH_KEY);
        setState({ status: 'signedOut', user: null, error: ended ? null : error });
      }
    })();
  }, [discovery, loadUser]);

  // Tarayıcıdan dönüş: yetki kodunu token'a çevir
  useEffect(() => {
    if (response?.type !== 'success' || !discovery || !request) return;
    (async () => {
      try {
        tokens.current = await AuthSession.exchangeCodeAsync(
          { clientId: config.clientId, code: response.params.code, redirectUri,
            extraParams: { code_verifier: request.codeVerifier } },
          discovery,
        );
        if (tokens.current.refreshToken) await SecureStore.setItemAsync(REFRESH_KEY, tokens.current.refreshToken);
        await loadUser();
      } catch (error) {
        setState({ status: 'signedOut', user: null, error });
      }
    })();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [response]);

  const value = useMemo(() => ({
    ...state,
    api,
    ready: Boolean(request && discovery),
    signIn: () => promptAsync(),
    signOut,
    connect,
    discoveryError,
  }), [state, api, request, discovery, promptAsync, signOut, connect, discoveryError]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth, AuthProvider içinde kullanılmalı');
  return ctx;
}
