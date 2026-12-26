package com.sau.erp.common.clienterror;

import com.sau.erp.support.IntegrationTestBase;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureObservability
class ClientErrorIntegrationTest extends IntegrationTestBase {

    private static final String TRACE_ID = "7bf92f3577b34da6a3ce929d0e0e4799";

    private final Logger logger = (Logger) LogManager.getLogger(ClientErrorController.class);
    private final List<String> logged = new CopyOnWriteArrayList<>();
    private final AbstractAppender appender = new AbstractAppender("client-error-test", null, null, true, Property.EMPTY_ARRAY) {
        @Override
        public void append(LogEvent event) {
            logged.add(event.getContextData().getValue("traceId") + " " + event.getMessage().getFormattedMessage());
        }
    };

    @BeforeEach
    void logu_dinle() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void dinlemeyi_birak() {
        logger.removeAppender(appender);
        appender.stop();
    }

    @Test
    void coken_sayfa_loglanir_ve_ayni_istegin_iz_numarasi_doner() throws Exception {
        mvc.perform(post("/api/v1/client-errors").with(user("ce-depo", "DEPO"))
                        .header("traceparent", "00-" + TRACE_ID + "-00f067aa0ba902b7-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("message", "x is not a function", "path", "/stok/durum"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.traceId").value(TRACE_ID));

        assertThat(logged).singleElement().asString()
                .startsWith(TRACE_ID + " Arayüz hatası: sayfa=/stok/durum mesaj=x is not a function");
    }

    @Test
    void satir_sonu_iceren_mesaj_ikinci_log_satiri_acamaz() throws Exception {
        mvc.perform(post("/api/v1/client-errors").with(user("ce-depo", "DEPO"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("message", "hata\r\nSAHTE KAYIT", "path", "/cari"))))
                .andExpect(status().isOk());

        assertThat(logged).singleElement().asString().contains("mesaj=hata SAHTE KAYIT");
    }

    @Test
    void cok_uzun_mesaj_reddedilir() throws Exception {
        mvc.perform(post("/api/v1/client-errors").with(user("ce-depo", "DEPO"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("message", "a".repeat(501), "path", "/cari"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void giris_yapmayan_bildirim_gonderemez() throws Exception {
        mvc.perform(post("/api/v1/client-errors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("message", "hata", "path", "/cari"))))
                .andExpect(status().isUnauthorized());
    }
}
