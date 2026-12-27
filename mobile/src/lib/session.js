// Saf JS (React Native bağımlılığı yok): birim testleri Node'da çalışır.
import { ApiError } from './apiCore.js';

const MARGIN_SECONDS = 30;
const ENDED = ['invalid_grant', 'invalid_client', 'unauthorized_client'];

/** Keycloak yenilemeyi reddetti mi? Ağ hatası oturumun bittiği anlamına gelmez. */
export function sessionEnded(error) {
  return ENDED.includes(error?.code);
}

/** Yanıt vermeyen sunucuda (yanlış IP, kapalı bilgisayar) dakikalarca beklemek yerine hata verir. */
export function withTimeout(promise, ms) {
  let timer;
  const timeout = new Promise((_, reject) => {
    timer = setTimeout(() => reject(new ApiError({ code: 'NETWORK', status: 0, message: 'Sunucu yanıt vermedi' })), ms);
  });
  return Promise.race([promise, timeout]).finally(() => clearTimeout(timer));
}

/** Erişim token'ı 30 sn içinde dolacaksa yenilenir. */
export function needsRefresh(token, nowSeconds = Date.now() / 1000) {
  return Boolean(token.expiresIn) && nowSeconds >= token.issuedAt + token.expiresIn - MARGIN_SECONDS;
}

/**
 * API istemcisinin token sağlayıcısı. Aynı anda gelen istekler tek yenilemeyi bekler. Oturum yalnızca Keycloak
 * reddederse kapanır; ağ kesintisinde istek hata verir, kayıtlı oturum korunur.
 */
export function createTokenGetter({ current, refresh, onSessionEnded }) {
  let inFlight = null;
  return async function getToken() {
    const token = current();
    if (!token) return null;
    if (!token.refreshToken || !needsRefresh(token)) return token.accessToken;
    try {
      inFlight ??= refresh(token).finally(() => { inFlight = null; });
      await inFlight;
    } catch (error) {
      if (sessionEnded(error)) {
        await onSessionEnded();
        return null;
      }
      throw new ApiError({
        code: 'NETWORK', status: 0, message: 'Kimlik sunucusuna ulaşılamadı. Bağlantınızı kontrol edip tekrar deneyin.',
      });
    }
    return current()?.accessToken ?? null;
  };
}
