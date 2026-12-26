package com.sau.erp.common.health;

import com.sau.erp.common.integrator.MockIntegratorFault;
import com.sau.erp.common.integrator.MockIntegratorFault.Kind;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Posta sunucuları ve entegratör ayrı sağlık grubundadır; kapanmaları uygulamayı sağlıksız göstermez. */
class ExternalHealthIntegrationTest extends IntegrationTestBase {

    private static final String EXTERNAL = "/actuator/health/external";
    private static final RequestPostProcessor YONETICI = user("sg-yonetici", "YONETICI");

    @Autowired MockIntegratorFault fault;
    @Autowired JavaMailSenderImpl sender;
    @Autowired List<ExternalHealthIndicator> indicators;

    private int smtpPort;

    @BeforeEach
    void hazirla() {
        MAILBOX.setUser("faturalar@example.com", "faturalar", "kutu-sifresi");
        smtpPort = sender.getPort();
        forget();
    }

    @AfterEach
    void arizayi_kaldir() {
        fault.set(Kind.NONE);
        sender.setPort(smtpPort);
        forget();
    }

    @Test
    void yonetici_uc_bagimliligi_ayrintisiyla_gorur() throws Exception {
        mvc.perform(get(EXTERNAL).with(YONETICI)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.smtp.status").value("UP"))
                .andExpect(jsonPath("$.components.imap.status").value("UP"))
                .andExpect(jsonPath("$.components.integrator.status").value("UP"))
                .andExpect(jsonPath("$.components.length()").value(3))
                .andExpect(content().string(not(containsString("kutu-sifresi"))));
    }

    @Test
    void hepsi_kapaliyken_uygulama_saglikli_kalir() throws Exception {
        fault.set(Kind.OFFLINE);
        sender.setPort(1);                      // dinleyen yok
        mvc.perform(get(EXTERNAL).with(YONETICI)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("UNREACHABLE"))
                .andExpect(jsonPath("$.components.integrator.details.neden", containsString("bağlanılamadı")))
                .andExpect(jsonPath("$.components.smtp.details.neden", containsString("bağlanılamadı")))
                .andExpect(jsonPath("$.components.imap.status").value("UP"));

        for (String path : List.of("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness")) {
            mvc.perform(get(path)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.components").doesNotExist());
        }
    }

    @Test
    void yanlis_imap_sifresi_nedeniyle_birlikte_gorunur() throws Exception {
        MAILBOX.setUser("faturalar@example.com", "faturalar", "degisti");
        mvc.perform(get(EXTERNAL + "/imap").with(YONETICI)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.details.neden", containsString("şifreyi kabul etmedi")));
    }

    @Test
    void yonetici_olmayan_goremez() throws Exception {
        for (String path : List.of(EXTERNAL, EXTERNAL + "/smtp")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).with(user("sg-muhasebe", "MUHASEBE"))).andExpect(status().isForbidden());
        }
        // Grup dışındaki yollardan da ulaşılamaz
        mvc.perform(get("/actuator/health/smtp")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health/smtp").with(YONETICI)).andExpect(status().isForbidden());
    }

    private void forget() {
        indicators.forEach(i -> ReflectionTestUtils.setField(i, "last", null));
    }
}
