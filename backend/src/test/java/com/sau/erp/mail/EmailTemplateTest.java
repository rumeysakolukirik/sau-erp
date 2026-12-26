package com.sau.erp.mail;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailTemplateTest {

    @Test
    void disaridan_gelen_deger_html_olarak_calismaz() {
        EmailTemplate t = new EmailTemplate().facts("Gönderen", "<img src=x onerror=alert(1)> A.Ş.");
        assertThat(t.html()).doesNotContain("<img").contains("&lt;img");
        assertThat(t.text()).contains("Gönderen: <img");
    }

    @Test
    void konudaki_satir_sonu_basliga_sizmaz() {
        assertThat(EmailOutbox.cleanSubject("Onay bekliyor: X\r\nBcc: baska@ornek.com"))
                .isEqualTo("Onay bekliyor: X Bcc: baska@ornek.com");
    }

    @Test
    void duz_metin_paragraflara_ayrilir() {
        assertThat(EmailTemplate.htmlFromText("Bir\n\nİki\nÜç")).contains(">Bir</p>").contains("İki<br>Üç");
    }
}
