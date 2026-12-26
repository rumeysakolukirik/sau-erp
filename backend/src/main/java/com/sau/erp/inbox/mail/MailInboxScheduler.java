package com.sau.erp.inbox.mail;

import com.sau.erp.common.exception.BusinessException;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Fatura posta kutusunu düzenli okur (varsayılan 5 dakikada bir). Kutu tanımlı değilse bir şey yapmaz. */
@Component
@ConditionalOnProperty(name = "erp.mail.scheduler-enabled", matchIfMissing = true)
class MailInboxScheduler {

    private static final Logger log = LogManager.getLogger(MailInboxScheduler.class);

    private final MailInboxReader reader;
    private final MailInboxProperties properties;

    MailInboxScheduler(MailInboxReader reader, MailInboxProperties properties) {
        this.reader = reader;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${erp.mail.inbox.poll-delay-ms:300000}", initialDelayString = "${erp.mail.inbox.initial-delay-ms:20000}")
    @SchedulerLock(name = "invoice-mailbox-poll", lockAtLeastFor = "PT4M")
    void poll() {
        if (!properties.configured()) {
            return;
        }
        try {
            reader.fetch();
        } catch (BusinessException e) {
            log.debug("Posta kutusu bu turda okunmadı: {}", e.getMessage());   // nedeni ekranda ve WARN kaydında
        }
    }
}
