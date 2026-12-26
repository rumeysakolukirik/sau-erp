package com.sau.erp.stock.domain;

/** Stok hareket türü (stock_movement.movement_type). Miktar işaretlidir: giriş +, çıkış -. */
public enum MovementType {
    PURCHASE, SALE, SALES_RETURN, PURCHASE_RETURN,
    TRANSFER_IN, TRANSFER_OUT, COUNT_ADJ, OPENING, REVERSAL,
    /** Fire: tarihi geçen veya bozulan malın imhası (SKT-04). */
    WASTE;

    /** Kullanıcının elle girebileceği türler. Diğerleri irsaliye/fatura/transferden oluşur. */
    public boolean isManual() {
        return this == OPENING || this == COUNT_ADJ;
    }
}
