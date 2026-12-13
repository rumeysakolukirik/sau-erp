package com.sau.erp.definition;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Uçtan uca entegrasyon testi: gerçek PostgreSQL (Testcontainers) üzerinde
 * Flyway V1 migration'ı çalışır, Hibernate şemayı doğrular (ddl-auto=validate),
 * API başlangıç verilerini döndürür. Token, spring-security-test ile verilir.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
class DefinitionIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired MockMvc mvc;

    private static org.springframework.test.web.servlet.request.RequestPostProcessor depo() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_DEPO"));
    }

    @Test
    void birimler_migration_baslangic_verisinden_gelir() throws Exception {
        mvc.perform(get("/api/v1/definitions/units").with(depo()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(7)));
    }

    @Test
    void kdv_oranlari_ve_para_birimleri_gelir() throws Exception {
        mvc.perform(get("/api/v1/definitions/vat-rates?activeOnly=true").with(depo()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(4)))
                .andExpect(jsonPath("$.data[3].rate").value(20.0));

        mvc.perform(get("/api/v1/definitions/currencies").with(depo()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.code == 'TRY')].symbol").value("₺"));
    }

    @Test
    void olmayan_birim_404_doner() throws Exception {
        mvc.perform(get("/api/v1/definitions/units/9999").with(depo()))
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
