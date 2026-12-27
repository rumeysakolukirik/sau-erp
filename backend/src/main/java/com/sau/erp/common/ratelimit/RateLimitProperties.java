package com.sau.erp.common.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.Map;

/** erp.rate-limit.* ayarları. Sınırı yazılmayan grup veya sıfırdan küçük eşit değer açılışta hata verir. */
@ConfigurationProperties("erp.rate-limit")
public record RateLimitProperties(@DefaultValue("true") boolean enabled, Map<RateLimitGroup, Integer> perMinute) {

    public RateLimitProperties {
        for (RateLimitGroup group : RateLimitGroup.values()) {
            Integer limit = perMinute == null ? null : perMinute.get(group);
            if (limit == null || limit < 1) {
                throw new IllegalArgumentException("erp.rate-limit.per-minute: " + group + " için 1 veya daha büyük bir sınır yazın");
            }
        }
    }
}
