package com.sau.erp.invoice.domain;

/**
 * Fatura durumu (İş Analiz §7.1). Satış: DRAFT → APPROVED → SENT → DELIVERED → (ACCEPTED | REJECTED),
 * hata durumunda ERROR, iptalde CANCELLED. Alış faturaları REGISTERED olarak kaydedilir (S6).
 */
public enum InvoiceStatus {
    DRAFT, APPROVED, SENT, DELIVERED, ACCEPTED, REJECTED, CANCELLED, ERROR, REGISTERED;

    /** Muhasebe etkisi (stok + cari) olan durumlar. */
    public boolean isPosted() {
        return this == APPROVED || this == SENT || this == DELIVERED || this == ACCEPTED || this == ERROR
                || this == REGISTERED;
    }
}
