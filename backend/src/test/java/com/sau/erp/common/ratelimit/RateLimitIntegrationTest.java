package com.sau.erp.common.ratelimit;

import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Kullanıcı başına istek sınırı. Hata bildiriminin sınırı application.yml'deki gibi dakikada 10'dur. */
class RateLimitIntegrationTest extends IntegrationTestBase {

    private static final int CLIENT_ERROR_LIMIT = 10;

    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;

    @Test
    void siniri_asan_kullanici_429_alir_digerleri_etkilenmez() throws Exception {
        RequestPostProcessor noisy = user("rl-gurultulu", "DEPO");
        for (int i = 0; i < CLIENT_ERROR_LIMIT; i++) {
            report(noisy).andExpect(status().isOk());
        }
        String retryAfter = report(noisy).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.error.message", containsString("çok fazla istek")))
                .andReturn().getResponse().getHeader(HttpHeaders.RETRY_AFTER);
        assertThat(Integer.parseInt(retryAfter)).isBetween(1, 60);

        report(user("rl-sakin", "DEPO")).andExpect(status().isOk());
        // Aynı kullanıcının diğer işleri sürer: her grubun sayacı ayrıdır, tanımlarda sınır yoktur
        mvc.perform(get("/api/v1/products").with(noisy)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/definitions/units").with(noisy)).andExpect(status().isOk());
    }

    @Test
    void rapor_disa_aktarma_ve_pdf_uclarinin_hepsinde_sinir_vardir() {
        int checked = 0;
        for (var entry : mappings.getHandlerMethods().entrySet()) {
            for (String path : entry.getKey().getPatternValues()) {
                RateLimitGroup expected = path.endsWith("export") || path.endsWith("/pdf") ? RateLimitGroup.EXPORT
                        : path.startsWith("/api/v1/reports/") ? RateLimitGroup.REPORT : null;
                if (expected == null) {
                    continue;
                }
                RateLimited limited = RateLimitInterceptor.find(entry.getValue());
                assertThat(limited).as(path).isNotNull();
                assertThat(limited.value()).as(path).isEqualTo(expected);
                checked++;
            }
        }
        assertThat(checked).isGreaterThanOrEqualTo(13);
    }

    private ResultActions report(RequestPostProcessor as) throws Exception {
        return mvc.perform(post("/api/v1/client-errors").with(as).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("message", "x is not a function", "path", "/stok"))));
    }
}
