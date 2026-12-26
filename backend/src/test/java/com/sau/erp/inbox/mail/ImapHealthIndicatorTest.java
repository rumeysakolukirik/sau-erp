package com.sau.erp.inbox.mail;

import com.sau.erp.common.health.ExternalHealthIndicator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ImapHealthIndicatorTest {

    @Test
    void tanimli_olmayan_posta_kutusu_ariza_sayilmaz() {
        var properties = new MailInboxProperties("", 993, true, null, null, "INBOX");
        var health = new ImapHealthIndicator(new ImapMailbox(properties, 1024), properties).health();
        assertThat(health.getStatus()).isEqualTo(ExternalHealthIndicator.NOT_CONFIGURED);
    }
}
