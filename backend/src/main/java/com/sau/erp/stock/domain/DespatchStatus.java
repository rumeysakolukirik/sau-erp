package com.sau.erp.stock.domain;

/** İrsaliye durumu. Yalnızca APPROVED stok hareketi üretir; INVOICED faturaya aktarılmıştır (S5). */
public enum DespatchStatus {
    DRAFT, APPROVED, INVOICED, CANCELLED
}
