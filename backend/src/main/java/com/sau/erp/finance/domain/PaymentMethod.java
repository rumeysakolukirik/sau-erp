package com.sau.erp.finance.domain;

public enum PaymentMethod {
    CASH, BANK_TRANSFER, CREDIT_CARD, CHEQUE, PROMISSORY_NOTE;

    public boolean isDocument() {
        return this == CHEQUE || this == PROMISSORY_NOTE;
    }
}
