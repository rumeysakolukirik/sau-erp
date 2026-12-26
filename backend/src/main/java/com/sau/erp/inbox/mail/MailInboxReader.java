package com.sau.erp.inbox.mail;

import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.inbox.mail.MailInboxDtos.FetchResult;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.FolderNotFoundException;
import jakarta.mail.MessagingException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/** Posta kutusunu okur, her e-postayı ayrı transaction'da işletir ve sonucu ekranda görünecek şekilde kaydeder. */
@Service
public class MailInboxReader {

    private static final Logger log = LogManager.getLogger(MailInboxReader.class);
    /** İlk okumada ve her turda geriye bakılan süre; işlenemeyen e-posta bu süre boyunca yeniden denenir. */
    private static final Duration WINDOW = Duration.ofDays(7);

    private final ImapMailbox mailbox;
    private final MailIntakeService intake;
    private final MailInboxProperties properties;
    private final JdbcTemplate jdbc;
    private final ReentrantLock running = new ReentrantLock();

    MailInboxReader(ImapMailbox mailbox, MailIntakeService intake, MailInboxProperties properties, JdbcTemplate jdbc) {
        this.mailbox = mailbox;
        this.intake = intake;
        this.properties = properties;
        this.jdbc = jdbc;
    }

    /** @throws BusinessException kutu tanımlı değilse, okuma sürüyorsa veya bağlanılamadıysa */
    public FetchResult fetch() {
        if (!properties.configured()) {
            throw new BusinessException("Fatura posta kutusu tanımlı değil (MAIL_INBOX_HOST)");
        }
        if (!running.tryLock()) {
            throw new BusinessException("Posta kutusu şu anda okunuyor; birazdan yeniden deneyin");
        }
        try {
            return read();
        } finally {
            running.unlock();
        }
    }

    private FetchResult read() {
        Instant started = Instant.now();
        AtomicInteger mails = new AtomicInteger();
        AtomicInteger files = new AtomicInteger();
        int failed;
        try {
            failed = mailbox.read(since(started), intake::isKnown, mail -> {
                try {
                    int count = intake.process(mail);
                    if (count > 0) {
                        mails.incrementAndGet();
                        files.addAndGet(count);
                    }
                    return true;
                } catch (RuntimeException e) {          // bir e-postanın hatası sıradakileri durdurmaz
                    log.error("E-posta işlenemedi: anahtar={}", mail.key(), e);
                    return false;
                }
            });
        } catch (MessagingException e) {
            String reason = reason(e);
            log.warn("Fatura posta kutusu okunamadı: {}", reason, e);
            jdbc.update("update inbox_mail_state set last_attempt_at = ?, last_error = ?", Timestamp.from(started), reason);
            throw new BusinessException(reason);
        }
        jdbc.update("update inbox_mail_state set last_attempt_at = ?, last_success_at = ?, last_error = ?",
                Timestamp.from(started), Timestamp.from(started),
                failed == 0 ? null : failed + " e-posta işlenemedi, bir sonraki okumada yeniden denenecek");
        FetchResult result = new FetchResult(mails.get(), files.get(), failed);
        if (mails.get() > 0 || failed > 0) {
            log.info("Fatura posta kutusu okundu: e-posta={} ek={} hatalı={}", result.mails(), result.files(), failed);
        }
        return result;
    }

    /** Uygulama uzun süre kapalı kaldıysa son başarılı okumadan başlanır; arada gelen fatura kaçmaz. */
    private Instant since(Instant now) {
        Instant window = now.minus(WINDOW);
        Timestamp last = jdbc.queryForObject("select last_success_at from inbox_mail_state", Timestamp.class);
        Instant resume = last == null ? window : last.toInstant().minus(Duration.ofDays(1));
        return resume.isBefore(window) ? resume : window;
    }

    private String reason(MessagingException e) {
        if (e instanceof AuthenticationFailedException) {
            return "Posta sunucusu kullanıcı adını veya şifreyi kabul etmedi (MAIL_INBOX_USERNAME / MAIL_INBOX_PASSWORD)";
        }
        if (e instanceof FolderNotFoundException) {
            return "Posta kutusunda \"" + properties.folder() + "\" klasörü yok (MAIL_INBOX_FOLDER)";
        }
        return "Posta sunucusuna bağlanılamadı (" + properties.host() + ":" + properties.port() + ")";
    }
}
