package com.sau.erp.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(String code, String message, List<FieldViolation> details) {

    public ApiError(String code, String message) {
        this(code, message, List.of());
    }

    /** Doğrulama hatalarında alan bazlı açıklama. */
    public record FieldViolation(String field, String message) {
    }
}
