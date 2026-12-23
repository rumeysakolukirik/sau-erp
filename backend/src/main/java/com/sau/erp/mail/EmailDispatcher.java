package com.sau.erp.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.util.List;

/**
 * Kuyruktaki e-postaları SMTP ile gönderir. SMTP konuşması transaction dışındadır: yavaş bir posta sunucusu
 * veritabanı bağlantısını tutmaz. Hata olursa 1 ve 5 dakika sonra yeniden dener, üçüncü hatada FAILED olur.
 */
@Component
public class EmailDispatcher {

    private static final Logger log = LogManager.getLogger(EmailDispatcher.class);
    /** Uygulamanın kendi gönderdiği e-postayı tanır; fatura kutusu aynı hesapsa geri okunmaz. */
    public static final String ERP_HEADER = "X-SAU-ERP";
    private static final int BATCH = 10;
    private static final Duration[] RETRY_AFTER = {Duration.ofMinutes(1), Duration.ofMinutes(5)};

    private final EmailOutbox outbox;
    private final JavaMailSender sender;
    private final MailProperties properties;
    private final String from;

    public EmailDispatcher(EmailOutbox outbox, JavaMailSender sender, MailProperties properties,
                           @Value("${spring.mail.username:}") String username) {
        this.outbox = outbox;
        this.sender = sender;
        this.properties = properties;
        this.from = notBlank(properties.from()) ? properties.from() : notBlank(username) ? username : "no-reply@erp.local";
    }

    /** Sırası gelen e-postaları gönderir; başarıyla gönderilen sayıyı döner. */
    public int dispatchDue() {
        int sent = 0;
        List<EmailOutbox.Claimed> batch = outbox.claim(BATCH);
        for (EmailOutbox.Claimed m : batch) {
            try {
                sender.send(toMime(m));
            } catch (Exception e) {
                failed(m, e);
                continue;
            }
            outbox.markSent(m.id());
            sent++;
            log.info("E-posta gönderildi: id={} deneme={}", m.id(), m.attempt());
        }
        return sent;
    }

    private void failed(EmailOutbox.Claimed m, Exception e) {
        Duration retry = m.attempt() >= EmailOutbox.MAX_ATTEMPTS ? null : RETRY_AFTER[m.attempt() - 1];
        String reason = e instanceof MailAuthenticationException
                ? "Posta sunucusu kullanıcı adını veya şifreyi kabul etmedi (MAIL_USERNAME / MAIL_PASSWORD)"
                : "Gönderilemedi: " + rootMessage(e);
        outbox.markError(m.id(), reason, retry);
        log.warn("E-posta gönderilemedi: id={} deneme={} yenidenDeneme={} neden={}", m.id(), m.attempt(), retry, reason);
    }

    private MimeMessage toMime(EmailOutbox.Claimed m) throws MessagingException, UnsupportedEncodingException {
        MimeMessage mime = sender.createMimeMessage();
        mime.setHeader(ERP_HEADER, "1");
        MimeMessageHelper h = new MimeMessageHelper(mime, true, "UTF-8");
        h.setFrom(new InternetAddress(from, "SAÜ ERP", "UTF-8"));
        if (properties.redirecting()) {
            h.setTo(properties.redirectTo());
            h.setSubject("[Asıl alıcı: " + m.recipient() + "] " + m.subject());
        } else {
            h.setTo(m.recipient());
            h.setSubject(m.subject());
        }
        if (m.html() == null) {
            h.setText(m.text());
        } else {
            h.setText(m.text(), m.html());
        }
        if (m.attachment() != null) {
            h.addAttachment(m.attachmentName(), new ByteArrayResource(m.attachment()), "application/pdf");
        }
        return mime;
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage().strip();
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
