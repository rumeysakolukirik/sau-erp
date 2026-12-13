package com.sau.erp.common.logging;

import org.apache.logging.log4j.ThreadContext;

/** O anki HTTP isteğinin kimliğine erişim (Log4j2 ThreadContext / MDC üzerinden). */
public final class RequestContext {

    public static final String REQUEST_ID = "requestId";
    public static final String HEADER = "X-Request-Id";

    private RequestContext() {
    }

    public static String requestId() {
        return ThreadContext.get(REQUEST_ID);
    }
}
