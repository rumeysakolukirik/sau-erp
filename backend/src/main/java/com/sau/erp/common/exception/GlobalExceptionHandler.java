package com.sau.erp.common.exception;

import com.sau.erp.common.api.ApiError;
import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.ratelimit.TooManyRequestsException;
import jakarta.validation.ConstraintViolationException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;

/** Tüm istisnaları standart {@link ApiResponse} formatına çevirir. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LogManager.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusiness(BusinessException ex) {
        log.info("İş kuralı hatası: code={} message={}", ex.code(), ex.getMessage());
        List<ApiError.FieldViolation> details = ex instanceof ValidationFailedException v ? v.violations() : List.of();
        return build(ex.code(), ex.getMessage(), details);
    }

    /** Sınırı aşan istekler log'u da doldurmasın diye ayrıca loglanmaz; istek satırı (429) yeterlidir. */
    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ApiResponse<Void>> handleTooManyRequests(TooManyRequestsException ex) {
        return ResponseEntity.status(ex.code().status())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfterSeconds()))
                .body(ApiResponse.fail(new ApiError(ex.code().name(), ex.getMessage())));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException ex) {
        List<ApiError.FieldViolation> details = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ApiError.FieldViolation(fe.getField(), fe.getDefaultMessage()))
                .toList();
        return build(ErrorCode.VALIDATION_ERROR, "Gönderilen bilgiler geçersiz", details);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraint(ConstraintViolationException ex) {
        List<ApiError.FieldViolation> details = ex.getConstraintViolations().stream()
                .map(v -> new ApiError.FieldViolation(v.getPropertyPath().toString(), v.getMessage()))
                .toList();
        return build(ErrorCode.VALIDATION_ERROR, "Gönderilen bilgiler geçersiz", details);
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(Exception ex) {
        log.debug("Hatalı istek: {}", ex.getMessage());
        return build(ErrorCode.BAD_REQUEST, "İstek okunamadı veya parametre hatalı", List.of());
    }

    /** Sunucunun çok parçalı istek sınırı (spring.servlet.multipart.max-file-size) aşıldı. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleUploadTooLarge(MaxUploadSizeExceededException ex) {
        log.info("Yükleme boyut sınırı aşıldı: {}", ex.getMessage());
        return build(ErrorCode.VALIDATION_ERROR, "Gönderilen bilgiler geçersiz",
                List.of(new ApiError.FieldViolation("file", "Dosya en fazla 10 MB olabilir")));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethod(HttpRequestMethodNotSupportedException ex) {
        return build(ErrorCode.BAD_REQUEST, "Bu uç nokta " + ex.getMethod() + " metodunu desteklemiyor", List.of());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResource(NoResourceFoundException ex) {
        return build(ErrorCode.NOT_FOUND, "Uç nokta bulunamadı: /" + ex.getResourcePath(), List.of());
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ApiResponse<Void>> handleOptimisticLock(ObjectOptimisticLockingFailureException ex) {
        log.warn("Eşzamanlı güncelleme çakışması: {}", ex.getMessage());
        return build(ErrorCode.CONCURRENT_UPDATE,
                "Kayıt siz düzenlerken başka biri tarafından değiştirildi. Lütfen sayfayı yenileyin.", List.of());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleIntegrity(DataIntegrityViolationException ex) {
        log.warn("Veri bütünlüğü hatası: {}", ex.getMostSpecificCause().getMessage());
        return build(ErrorCode.CONFLICT, "Kayıt veritabanı kurallarıyla çelişiyor (tekrarlı veya bağlı kayıt)", List.of());
    }

    /** @PreAuthorize reddi controller'dan fırlar; filtre seviyesindekiler RestAuthHandlers'ta. */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        log.warn("Yetkisiz erişim: {}", ex.getMessage());
        return build(ErrorCode.FORBIDDEN, "Bu işlem için yetkiniz yok", List.of());
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthentication(AuthenticationException ex) {
        return build(ErrorCode.UNAUTHORIZED, "Oturum açmanız gerekiyor", List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception ex) {
        log.error("Beklenmeyen hata", ex);
        return build(ErrorCode.INTERNAL_ERROR, "Beklenmeyen bir hata oluştu", List.of());
    }

    private ResponseEntity<ApiResponse<Void>> build(ErrorCode code, String message, List<ApiError.FieldViolation> details) {
        return ResponseEntity.status(code.status())
                .body(ApiResponse.fail(new ApiError(code.name(), message, details)));
    }
}
