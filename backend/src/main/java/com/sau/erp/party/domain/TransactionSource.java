package com.sau.erp.party.domain;

/** Cari hareketin kaynağı (party_transaction.source_type). */
public enum TransactionSource {
    SALES_INVOICE, PURCHASE_INVOICE, SALES_RETURN, PURCHASE_RETURN,
    COLLECTION, PAYMENT, CHEQUE, OPENING, ADJUSTMENT, EXCHANGE_DIFFERENCE, REVERSAL;

    /** Kullanıcının elle girebileceği türler (CAR-05). Diğerleri belgelerden otomatik oluşur. */
    public boolean isManual() {
        return this == OPENING || this == ADJUSTMENT;
    }
}
