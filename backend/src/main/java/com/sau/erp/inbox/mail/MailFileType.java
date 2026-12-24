package com.sau.erp.inbox.mail;

import java.util.Locale;

/** Ekin türü. E-postanın bildirdiği içerik türü güvenilmez (çoğu "octet-stream"); uzantıya bakılır, içeriği ayrıca denetlenir. */
public enum MailFileType {
    XML("application/xml"), PDF("application/pdf"), OTHER(null);

    private final String contentType;

    MailFileType(String contentType) {
        this.contentType = contentType;
    }

    String contentType() {
        return contentType;
    }

    static MailFileType of(String fileName) {
        String name = fileName.toLowerCase(Locale.ROOT);
        return name.endsWith(".xml") ? XML : name.endsWith(".pdf") ? PDF : OTHER;
    }
}
