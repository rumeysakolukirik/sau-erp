package com.sau.erp.inbox.mail;

import com.sau.erp.common.health.ExternalHealthIndicator;
import jakarta.mail.MessagingException;
import org.springframework.boot.actuate.health.Health;
import org.springframework.stereotype.Component;

/** Fatura posta kutusuna (IMAP) bağlanılabiliyor mu; e-posta okumaz. Kutu tanımlı değilse arıza sayılmaz. */
@Component
class ImapHealthIndicator extends ExternalHealthIndicator {

    private final ImapMailbox mailbox;
    private final MailInboxProperties properties;

    ImapHealthIndicator(ImapMailbox mailbox, MailInboxProperties properties) {
        this.mailbox = mailbox;
        this.properties = properties;
    }

    @Override
    protected Health check() throws MessagingException {
        if (!properties.configured()) {
            return Health.status(NOT_CONFIGURED).withDetail("neden", "Posta kutusu tanımlı değil (MAIL_INBOX_HOST)").build();
        }
        try {
            mailbox.checkConnection();
        } catch (MessagingException e) {
            throw new MessagingException(mailbox.reason(e));
        }
        return Health.up().withDetail("sunucu", properties.host() + ":" + properties.port()).build();
    }
}
