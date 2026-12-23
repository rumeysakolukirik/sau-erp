package com.sau.erp.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** erp.mail.* ayarları. SMTP sunucusu ve şifre spring.mail.* altındadır. */
@ConfigurationProperties("erp.mail")
public record MailProperties(String from, String redirectTo, String appUrl) {

    /** Uygulama içi sayfaya tam adres. */
    public String link(String path) {
        return appUrl.replaceAll("/+$", "") + path;
    }

    public boolean redirecting() {
        return redirectTo != null && !redirectTo.isBlank();
    }
}
