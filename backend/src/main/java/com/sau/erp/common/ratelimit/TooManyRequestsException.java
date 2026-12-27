package com.sau.erp.common.ratelimit;

import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;

/** Kullanıcı bu uç nokta grubunun istek sınırını aştı (HTTP 429). */
public class TooManyRequestsException extends BusinessException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(long retryAfterSeconds) {
        super(ErrorCode.TOO_MANY_REQUESTS,
                "Kısa sürede çok fazla istek gönderdiniz. " + retryAfterSeconds + " saniye sonra yeniden deneyin.");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
