package com.sau.erp.inbox.mail;

import java.time.Instant;
import java.util.List;

/**
 * Posta kutusundan okunan e-posta.
 *
 * @param key           Message-ID ve gönderenden üretilen SHA-256
 * @param senderForged  posta sunucusu gönderen adresini doğrulayamadı (dmarc=fail)
 */
record IncomingMail(String key, String senderAddress, String senderName, String subject, Instant sentAt,
                    boolean senderForged, List<File> files) {

    /** @param content sınırdan büyük dosyada null; içerik belleğe alınmaz */
    record File(String name, byte[] content) {
    }
}
