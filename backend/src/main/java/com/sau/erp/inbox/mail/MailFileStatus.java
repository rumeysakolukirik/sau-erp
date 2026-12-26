package com.sau.erp.inbox.mail;

/** E-posta ekinin durumu. WAITING ve QUARANTINED kullanıcıdan iş bekler. */
public enum MailFileStatus {
    IMPORTED, WAITING, QUARANTINED, DUPLICATE, REJECTED, DISMISSED
}
