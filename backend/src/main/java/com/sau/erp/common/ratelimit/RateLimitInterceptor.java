package com.sau.erp.common.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.security.Principal;
import java.time.Duration;

/**
 * {@link RateLimited} uç noktalarda kullanıcı başına istek sınırı (token bucket, Bucket4j).
 *
 * <p>Kova dolu başlar: kullanıcı sınır kadar isteği art arda yapabilir, sonra kova dakikada aynı hızla dolar.
 * Sayaç bu kopyanın belleğindedir; istek başına veritabanına gidilmez, buna karşılık sınır kopya başınadır.
 */
class RateLimitInterceptor implements HandlerInterceptor {

    private record Key(RateLimitGroup group, String username) {
    }

    private final RateLimitProperties properties;
    /** Kova bir dakikada dolduğu için, iki dakika kullanılmayan sayacın silinmesi kimseye fazladan hak vermez. */
    private final Cache<Key, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(2)).maximumSize(10_000).build();

    RateLimitInterceptor(RateLimitProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Principal user = request.getUserPrincipal();
        RateLimited limited = handler instanceof HandlerMethod method ? find(method) : null;
        if (!properties.enabled() || limited == null || user == null) {
            return true;
        }
        ConsumptionProbe probe = buckets.get(new Key(limited.value(), user.getName()), this::newBucket)
                .tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            throw new TooManyRequestsException(Duration.ofNanos(probe.getNanosToWaitForRefill()).toSeconds() + 1);
        }
        return true;
    }

    static RateLimited find(HandlerMethod method) {
        RateLimited onMethod = method.getMethodAnnotation(RateLimited.class);
        return onMethod != null ? onMethod
                : AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), RateLimited.class);
    }

    private Bucket newBucket(Key key) {
        int limit = properties.perMinute().get(key.group());
        return Bucket.builder()
                .addLimit(l -> l.capacity(limit).refillGreedy(limit, Duration.ofMinutes(1)))
                .build();
    }
}
