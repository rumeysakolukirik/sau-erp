package com.sau.erp.common.integrator;

/**
 * Kalıcı hata: entegratör isteği bağlantı ayarları yüzünden kabul etmedi (yanlış şifre, kapalı hesap; HTTP 401/403).
 * Yeniden denemek sonucu değiştirmez; kullanıcıya gösterilir ve ayar düzelene kadar beklenir.
 */
public class IntegratorPermanentException extends RuntimeException {

    /** Gönderim kayıtlarına yazılan yanıt kodu. */
    public static final String CODE = "BAGLANTI_AYARI";

    public IntegratorPermanentException(String message) {
        super(message);
    }
}
