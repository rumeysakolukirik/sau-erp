package com.sau.erp.common.ratelimit;

/** Aynı sayacı paylaşan uç noktalar. Sınırlar erp.rate-limit.per-minute altındadır. */
public enum RateLimitGroup {
    CLIENT_ERROR,
    EXPORT,
    REPORT,
    SEARCH
}
