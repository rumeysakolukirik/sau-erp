// Saf JS: keycloak nesnesi dışarıdan verilir, birim testleri tarayıcısız çalışır.

/** Keycloak oturumu gerçekten bitti mi? Ağ kesintisi veya 5xx oturumun bittiği anlamına gelmez. */
export function sessionEnded(error) {
  const status = error?.response?.status;
  return status === 400 || status === 401;
}

/**
 * Token sağlayıcı: süresi 30 sn içinde dolacaksa token'ı yeniler. Oturum bittiyse giriş sayfasına yönlendirir;
 * kimlik sunucusuna geçici olarak ulaşılamıyorsa sayfada kalır, doldurulan form kaybolmaz.
 */
export function createTokenProvider(keycloak) {
  return async function freshToken() {
    if (!keycloak.refreshToken) {
      keycloak.login();
      throw new Error('Oturum süresi doldu');
    }
    try {
      await keycloak.updateToken(30);
    } catch (error) {
      if (sessionEnded(error)) {
        keycloak.login();
        throw new Error('Oturum süresi doldu');
      }
      throw new Error('Kimlik sunucusuna ulaşılamadı. Bağlantınızı kontrol edip tekrar deneyin.');
    }
    return keycloak.token;
  };
}
