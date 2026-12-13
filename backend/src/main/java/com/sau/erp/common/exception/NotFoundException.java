package com.sau.erp.common.exception;

public class NotFoundException extends BusinessException {

    public NotFoundException(String entity, Object id) {
        super(ErrorCode.NOT_FOUND, entity + " bulunamadı: " + id);
    }
}
