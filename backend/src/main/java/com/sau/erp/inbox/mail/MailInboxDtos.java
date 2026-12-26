package com.sau.erp.inbox.mail;

import java.time.Instant;

public final class MailInboxDtos {

    private MailInboxDtos() {
    }

    /** Gelen bir e-posta eki. Tedarikçi alanları, gönderen adresi bir cari kartta yazılıysa doludur. */
    public record MailFileDto(long id, String fileName, MailFileType fileType, MailFileStatus status, String reason,
                              Long attachmentId, Long inboxDocumentId, String inboxInvoiceNo, String senderAddress,
                              String senderName, String subject, Instant sentAt, Long partyId, String partyCode,
                              String partyName, String partyTaxId) {
    }

    /** @param configured posta kutusu bağlantısı tanımlı mı */
    public record MailStateDto(boolean configured, String folder, Instant lastAttemptAt, Instant lastSuccessAt,
                               String lastError, long openCount) {
    }

    /** @param mails yeni alınan e-posta, files eklerin sayısı, failed işlenemeyip yeniden denenecek e-posta */
    public record FetchResult(int mails, int files, int failed) {
    }
}
