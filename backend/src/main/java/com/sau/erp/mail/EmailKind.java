package com.sau.erp.mail;

import java.util.List;

/** Giden e-postanın türü (email_message.kind). */
public enum EmailKind {
    APPROVAL_REQUEST, APPROVAL_RESULT, DEADLINE, DAILY_SUMMARY, INVOICE, STATEMENT, DUE_REMINDER, TEST;

    /** Müşteriye giden türler. Diğerleri çalışana giden bildirimlerdir. */
    public static final List<EmailKind> CUSTOMER = List.of(INVOICE, STATEMENT, DUE_REMINDER);

    public boolean isCustomer() {
        return CUSTOMER.contains(this);
    }
}
