package com.sau.erp.common.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Her isteğe bir requestId atar (trace id varsa X-Trace-Id olarak da döner) (gelen X-Request-Id başlığı geçerliyse onu kullanır),
 * yanıta ekler ve istek/yanıt özetini loglar: metot, yol, durum kodu, süre.
 * Gövdeler kişisel/finansal veri içerebileceği için loglanmaz.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)   // Spring'in gözlem filtresinden (HIGHEST+1) sonra: traceId MDC'de hazır
public class RequestLoggingFilter extends OncePerRequestFilter {

    private static final Logger log = LogManager.getLogger("http");
    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    private final long slowRequestMs;

    public RequestLoggingFilter(@Value("${erp.logging.slow-request-ms:2000}") long slowRequestMs) {
        this.slowRequestMs = slowRequestMs;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(RequestContext.HEADER);
        String requestId = incoming != null && SAFE_ID.matcher(incoming).matches()
                ? incoming
                : UUID.randomUUID().toString();

        ThreadContext.put(RequestContext.REQUEST_ID, requestId);
        response.setHeader(RequestContext.HEADER, requestId);
        String traceId = RequestContext.traceId();
        if (traceId != null) {
            response.setHeader(RequestContext.TRACE_HEADER, traceId);
        }
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long ms = (System.nanoTime() - start) / 1_000_000;
            int status = response.getStatus();
            String query = request.getQueryString() == null ? "" : "?" + request.getQueryString();
            if (status >= 500) {
                log.error("{} {}{} -> {} ({} ms)", request.getMethod(), request.getRequestURI(), query, status, ms);
            } else if (ms > slowRequestMs) {
                log.warn("YAVAŞ İSTEK {} {}{} -> {} ({} ms)", request.getMethod(), request.getRequestURI(), query, status, ms);
            } else {
                log.info("{} {}{} -> {} ({} ms)", request.getMethod(), request.getRequestURI(), query, status, ms);
            }
            ThreadContext.remove(RequestContext.REQUEST_ID);
        }
    }
}
