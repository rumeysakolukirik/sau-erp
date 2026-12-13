package com.sau.erp.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sau.erp.common.api.ApiError;
import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Filtre seviyesindeki 401/403 hatalarını da standart ApiResponse formatında döndürür. */
public class RestAuthHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private static final Logger log = LogManager.getLogger(RestAuthHandlers.class);

    private final ObjectMapper objectMapper;

    public RestAuthHandlers(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        log.info("Kimlik doğrulanamadı: {} {} ({})", request.getMethod(), request.getRequestURI(), ex.getMessage());
        write(response, ErrorCode.UNAUTHORIZED, "Oturum açmanız gerekiyor veya oturumunuzun süresi doldu");
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        log.warn("Yetkisiz erişim denemesi: {} {} kullanıcı={}", request.getMethod(), request.getRequestURI(),
                request.getUserPrincipal() != null ? request.getUserPrincipal().getName() : "-");
        write(response, ErrorCode.FORBIDDEN, "Bu işlem için yetkiniz yok");
    }

    private void write(HttpServletResponse response, ErrorCode code, String message) throws IOException {
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getOutputStream(), ApiResponse.fail(new ApiError(code.name(), message)));
    }
}
