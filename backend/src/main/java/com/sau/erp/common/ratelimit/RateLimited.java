package com.sau.erp.common.ratelimit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Uç noktaya kullanıcı başına istek sınırı koyar. Metottaki, sınıftakinin yerine geçer. */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimited {

    RateLimitGroup value();
}
