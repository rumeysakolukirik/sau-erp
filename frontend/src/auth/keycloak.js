import Keycloak from 'keycloak-js';

// Tek Keycloak örneği. Ayarlar .env (VITE_*) ile değiştirilebilir.
export const keycloak = new Keycloak({
  url: import.meta.env.VITE_KEYCLOAK_URL ?? 'http://localhost:8180',
  realm: import.meta.env.VITE_KEYCLOAK_REALM ?? 'erp',
  clientId: import.meta.env.VITE_KEYCLOAK_CLIENT_ID ?? 'erp-web',
});

let initPromise = null;

/**
 * Keycloak'ı bir kez başlatır (React StrictMode efektleri iki kez çalıştırır; ikinci init hata verir).
 * Oturum yoksa kullanıcı Keycloak giriş sayfasına yönlendirilir (Authorization Code + PKCE).
 */
export function initKeycloak() {
  initPromise ??= keycloak.init({
    onLoad: 'login-required',
    pkceMethod: 'S256',
    checkLoginIframe: false,
  });
  return initPromise;
}

/** Süresi 30 sn içinde dolacaksa token'ı yeniler ve geçerli token'ı döner. */
export async function freshToken() {
  try {
    await keycloak.updateToken(30);
  } catch {
    keycloak.login();
    throw new Error('Oturum süresi doldu');
  }
  return keycloak.token;
}
