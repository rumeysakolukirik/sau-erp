package com.sau.erp.inbox.domain;

/** Gelen kutusu durumu (İş Analiz §7.2). */
public enum InboxStatus {
    NEW, IN_REVIEW, PENDING_APPROVAL, ACCEPTED, REJECTED, REGISTERED;

    public boolean isOpen() {
        return this == NEW || this == IN_REVIEW || this == PENDING_APPROVAL;
    }
}
