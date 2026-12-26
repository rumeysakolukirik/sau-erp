package com.sau.erp.stock.domain;

/** Tarih türü. STT (son tüketim) geçince satış yasaktır; TETT (tavsiye edilen tüketim) geçince karar yetkilinindir (BR-29). */
public enum ExpiryKind {
    STT, TETT
}
