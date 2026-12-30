package com.sau.erp.definition;

import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Uçtan uca entegrasyon testi: gerçek PostgreSQL (Testcontainers) üzerinde
 * Flyway migration'ları çalışır, Hibernate şemayı doğrular (ddl-auto=validate),
 * API başlangıç verilerini döndürür.
 */
class DefinitionIntegrationTest extends IntegrationTestBase {

    @Test
    void birimler_migration_baslangic_verisinden_gelir() throws Exception {
        mvc.perform(get("/api/v1/definitions/units").with(user("depo", "DEPO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].code",
                        // Veritabanı ortaktır; başka testlerin eklediği birimler de listede olabilir
                        hasItems("ADET", "KG", "LT")));
    }

    @Test
    void kdv_oranlari_ve_para_birimleri_gelir() throws Exception {
        mvc.perform(get("/api/v1/definitions/vat-rates?activeOnly=true").with(user("depo", "DEPO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(4)))
                .andExpect(jsonPath("$.data[3].rate").value(20.0));

        mvc.perform(get("/api/v1/definitions/currencies").with(user("depo", "DEPO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.code == 'TRY')].symbol").value("₺"));
    }

    @Test
    void olmayan_birim_404_doner() throws Exception {
        mvc.perform(get("/api/v1/definitions/units/9999").with(user("depo", "DEPO")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    @Test
    void tokensiz_istek_401_doner() throws Exception {
        mvc.perform(get("/api/v1/definitions/units"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void health_endpoint_tokensiz_UP_doner() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
