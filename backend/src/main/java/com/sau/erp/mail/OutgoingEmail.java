package com.sau.erp.mail;

/** Kuyruğa yazılacak e-posta. eventKey doluysa aynı olay için ikinci kez yazılmaz. */
public record OutgoingEmail(EmailKind kind, EmailStatus status, String eventKey, String recipient, String subject,
                            String text, String html, String attachmentName, byte[] attachment, Long partyId,
                            Long invoiceId, Long createdBy) {

    /** Çalışana giden bildirim. */
    static OutgoingEmail notification(EmailKind kind, String eventKey, String recipient, String subject,
                                      EmailTemplate body, Long createdBy) {
        return new OutgoingEmail(kind, EmailStatus.PENDING, eventKey, recipient, subject, body.text(), body.html(),
                null, null, null, null, createdBy);
    }
}
