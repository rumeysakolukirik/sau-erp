package com.sau.erp.common.integrator;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Entegratör bağlantısının ayarları (.env: INTEGRATOR_*). Fatura gönderimi ve mükellef sorgusu aynı sağlayıcıdan
 * yapılır; ayrı seçilebilseydi gerçek fatura sahte mükellef listesine göre kesilebilirdi.
 */
@ConfigurationProperties("erp.integrator")
public record IntegratorProperties(@DefaultValue(MOCK) String provider, String baseUrl, String username, String password,
                                   @DefaultValue("5s") Duration connectTimeout, @DefaultValue("30s") Duration readTimeout) {

    public static final String MOCK = "mock";

    /** Bir çağrının en uzun sürebileceği zaman. */
    public Duration callTimeout() {
        return connectTimeout.plus(readTimeout);
    }

    /** Şifre log'a düşmesin. */
    @Override
    public String toString() {
        return "IntegratorProperties[provider=" + provider + ", baseUrl=" + baseUrl + "]";
    }
}
