package com.sau.erp.inbox.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** erp.mail.inbox.* ayarları: fatura posta kutusunun IMAP bağlantısı. Sunucu adı boşsa okuma kapalıdır. */
@ConfigurationProperties("erp.mail.inbox")
public record MailInboxProperties(String host, @DefaultValue("993") int port, @DefaultValue("true") boolean ssl,
                                  String username, String password, @DefaultValue("INBOX") String folder) {

    public boolean configured() {
        return host != null && !host.isBlank();
    }

    /** Şifre log'a veya hata mesajına düşmesin. */
    @Override
    public String toString() {
        return "MailInboxProperties[host=" + host + ", port=" + port + ", ssl=" + ssl + ", folder=" + folder + "]";
    }
}
