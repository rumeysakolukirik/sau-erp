package com.sau.erp.common.logging;

import org.apache.logging.log4j.ThreadContext;

/**
 * O anki HTTP isteğinin kimlikleri (Log4j2 ThreadContext / MDC üzerinden):
 * requestId (bizim filtremiz) ve traceId / spanId (Micrometer Tracing, W3C traceparent ile uyumlu).
 */
public final class RequestContext {

    public static final String REQUEST_ID = "requestId";
    public static final String TRACE_ID = "traceId";
    public static final String HEADER = "X-Request-Id";
    public static final String TRACE_HEADER = "X-Trace-Id";

    private RequestContext() {
    }

    public static String requestId() {
        return ThreadContext.get(REQUEST_ID);
    }

    public static String traceId() {
        return ThreadContext.get(TRACE_ID);
    }

    /** Denetim kayıtları için 32 karakterlik iz: varsa W3C trace id (32 hex), yoksa requestId. */
    public static String traceOrRequestId() {
        String trace = traceId();
        if (trace != null && !trace.isBlank()) {
            return trace.length() > 32 ? trace.substring(0, 32) : trace;
        }
        String id = requestId();
        if (id == null) {
            return null;
        }
        String compact = id.replace("-", "");
        return compact.length() > 32 ? compact.substring(0, 32) : compact;
    }
}
