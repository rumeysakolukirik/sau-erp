package com.sau.erp.transfer.domain;

/** Öneri, onay, sevk, teslim. Stok yalnızca SHIPPED ve RECEIVED geçişlerinde değişir (TRF-02). */
public enum TransferStatus {
    PROPOSED, APPROVED, SHIPPED, RECEIVED, REJECTED, CANCELLED
}
