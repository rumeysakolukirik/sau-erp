package com.sau.erp.mail;

import com.sau.erp.common.health.ExternalHealthIndicator;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import org.springframework.boot.actuate.health.Health;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import java.util.Properties;

/** Giden posta sunucusuna (SMTP) bağlanıp giriş yapılabiliyor mu; e-posta göndermez. */
@Component
class SmtpHealthIndicator extends ExternalHealthIndicator {

    private static final String TIMEOUT_MS = "3000";

    private final JavaMailSenderImpl sender;

    SmtpHealthIndicator(JavaMailSenderImpl sender) {
        this.sender = sender;
    }

    @Override
    protected Health check() throws MessagingException {
        String address = sender.getHost() + ":" + sender.getPort();
        try {
            probe().testConnection();
        } catch (AuthenticationFailedException e) {
            throw new MessagingException("Posta sunucusu kullanıcı adını veya şifreyi kabul etmedi (" + address + ")");
        } catch (MessagingException e) {
            throw new MessagingException("Posta sunucusuna bağlanılamadı (" + address + ")");
        }
        return Health.up().withDetail("sunucu", address).build();
    }

    /** Aynı ayarlar, kısa süre sınırı: sağlık adresi yavaş posta sunucusunu beklemesin. */
    private JavaMailSenderImpl probe() {
        JavaMailSenderImpl copy = new JavaMailSenderImpl();
        copy.setHost(sender.getHost());
        copy.setPort(sender.getPort());
        copy.setProtocol(sender.getProtocol());
        copy.setUsername(sender.getUsername());
        copy.setPassword(sender.getPassword());
        Properties p = new Properties();
        p.putAll(sender.getJavaMailProperties());
        for (String key : new String[]{"connectiontimeout", "timeout", "writetimeout"}) {
            p.setProperty("mail.smtp." + key, TIMEOUT_MS);
        }
        copy.setJavaMailProperties(p);
        return copy;
    }
}
