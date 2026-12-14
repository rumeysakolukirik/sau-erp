package com.sau.erp.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.sau.erp.common.logging.RequestContext;

import java.time.Instant;

/**
 * Tüm REST uç noktalarının döndürdüğü standart zarf.
 *
 * <pre>
 * { "success": true,  "data": {...}, "requestId": "...", "timestamp": "..." }
 * { "success": false, "error": {"code": "NOT_FOUND", "message": "..."}, "requestId": "...", "traceId": "...", "timestamp": "..." }
 * </pre>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(boolean success, T data, ApiError error, String requestId, String traceId,
                             Instant timestamp) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, RequestContext.requestId(), RequestContext.traceId(), Instant.now());
    }

    public static ApiResponse<Void> fail(ApiError error) {
        return new ApiResponse<>(false, null, error, RequestContext.requestId(), RequestContext.traceId(), Instant.now());
    }
}
