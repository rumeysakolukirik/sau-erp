package com.sau.erp.finance.domain;

/** Kasa/banka hareket türü (treasury_movement.movement_type). */
public enum TreasuryMovementType {
    COLLECTION, PAYMENT, TRANSFER_IN, TRANSFER_OUT, CHEQUE_COLLECT, CHEQUE_PAY, EXPENSE, INCOME, OPENING, REVERSAL;

    /** Kullanıcının doğrudan girebileceği türler (FIN-08); diğerleri belgelerden oluşur. */
    public boolean isManual() {
        return this == EXPENSE || this == INCOME || this == OPENING;
    }
}
