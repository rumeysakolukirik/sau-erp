package com.sau.erp.common.exception;

/** İş kuralı ihlalleri için temel istisna. Service katmanından fırlatılır. */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;

    public BusinessException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public BusinessException(String message) {
        this(ErrorCode.BUSINESS_RULE_VIOLATION, message);
    }

    public ErrorCode code() {
        return code;
    }
}
