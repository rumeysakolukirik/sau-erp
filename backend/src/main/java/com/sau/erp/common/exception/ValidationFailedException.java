package com.sau.erp.common.exception;

import com.sau.erp.common.api.ApiError;

import java.util.List;

/** Service katmanında tespit edilen alan bazlı doğrulama hataları (ör. VKN algoritması). 400 VALIDATION_ERROR. */
public class ValidationFailedException extends BusinessException {

    private final List<ApiError.FieldViolation> violations;

    public ValidationFailedException(List<ApiError.FieldViolation> violations) {
        super(ErrorCode.VALIDATION_ERROR, "Gönderilen bilgiler geçersiz");
        this.violations = List.copyOf(violations);
    }

    public static ValidationFailedException of(String field, String message) {
        return new ValidationFailedException(List.of(new ApiError.FieldViolation(field, message)));
    }

    public List<ApiError.FieldViolation> violations() {
        return violations;
    }
}
