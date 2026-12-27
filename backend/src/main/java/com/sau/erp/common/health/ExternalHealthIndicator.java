package com.sau.erp.common.health;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.actuate.health.Status;

import java.time.Duration;
import java.time.Instant;

/**
 * Dış bağımlılığın sağlığı; yalnızca /actuator/health/external grubunda görünür.
 *
 * <p>Arıza DOWN değil {@link #UNREACHABLE} olarak bildirilir. Spring Boot bu durumu yalnızca external grubunun
 * sıralamasında tanır (application.yml); böylece posta sunucusu veya entegratör kapanınca genel sağlık, liveness ve
 * readiness UP kalır, Kubernetes uygulamayı yeniden başlatmaz.
 */
public abstract class ExternalHealthIndicator implements HealthIndicator {

    public static final Status UNREACHABLE = new Status("UNREACHABLE");
    public static final Status NOT_CONFIGURED = new Status("NOT_CONFIGURED");

    /** Adres sık sorulsa da dış sunucuya en çok bu aralıkla bağlanılır. */
    static final Duration CACHE = Duration.ofSeconds(30);

    private Health last;
    private Instant checkedAt = Instant.MIN;

    /** Bağlantıyı dener. Fırlattığı istisnanın mesajı yöneticiye gösterilir; şifre içermemelidir. */
    protected abstract Health check() throws Exception;

    @Override
    public final synchronized Health health() {
        Instant now = Instant.now();
        if (last == null || now.isAfter(checkedAt.plus(CACHE))) {
            Health result;
            try {
                result = check();
            } catch (Exception e) {
                result = Health.status(UNREACHABLE).withDetail("neden", String.valueOf(e.getMessage())).build();
            }
            last = Health.status(result.getStatus()).withDetails(result.getDetails()).withDetail("denendi", now.toString()).build();
            checkedAt = now;
        }
        return last;
    }
}
