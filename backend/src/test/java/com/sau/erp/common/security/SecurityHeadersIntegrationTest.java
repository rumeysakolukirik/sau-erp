package com.sau.erp.common.security;

import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * API yanıtlarındaki güvenlik başlıkları Spring Security'den gelir; web arayüzünün nginx'i bunları
 * /api/ için tekrar eklemez (frontend/nginx.conf). Bu test, birisi başlıkları kapatırsa yakalar.
 */
class SecurityHeadersIntegrationTest extends IntegrationTestBase {

    @Test
    void api_yaniti_guvenlik_basliklarini_tasir() throws Exception {
        mvc.perform(get("/api/v1/definitions/units").with(user("sh-depo", "DEPO")))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
    }

    @Test
    void yetkisiz_istek_de_ayni_basliklarla_401_doner() throws Exception {
        mvc.perform(get("/api/v1/definitions/units"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"));
    }
}
