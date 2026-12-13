package com.sau.erp.user;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import com.sau.erp.user.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CurrentUserIntegrationTest extends IntegrationTestBase {

    @Autowired AppUserRepository repository;

    private static final UUID KEYCLOAK_ID = UUID.fromString("7d1e2c3b-4a59-4f6e-8d7c-0b1a2c3d4e5f");

    private static RequestPostProcessor muhasebeKullanicisi() {
        return jwt()
                .jwt(j -> j.subject(KEYCLOAK_ID.toString())
                        .claim("preferred_username", "me-test-muhasebe")
                        .claim("given_name", "Mehmet")
                        .claim("family_name", "Demir")
                        .claim("email", "muhasebe@erp.local"))
                .authorities(
                        new SimpleGrantedAuthority("ROLE_MUHASEBE"),
                        new SimpleGrantedAuthority("ROLE_MFA_REQUIRED"),
                        new SimpleGrantedAuthority("ROLE_offline_access"));
    }

    @Test
    void me_kullaniciyi_doner_yalnizca_uygulama_rollerini_listeler_ve_app_user_kaydini_bir_kez_olusturur() throws Exception {
        Integer firstId = null;
        for (int i = 0; i < 2; i++) {
            String body = mvc.perform(get("/api/v1/me").with(muhasebeKullanicisi()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.username").value("me-test-muhasebe"))
                    .andExpect(jsonPath("$.data.fullName").value("Mehmet Demir"))
                    .andExpect(jsonPath("$.data.email").value("muhasebe@erp.local"))
                    .andExpect(jsonPath("$.data.roles", contains("MUHASEBE")))
                    .andReturn().getResponse().getContentAsString();
            Integer id = JsonPath.read(body, "$.data.id");
            if (firstId == null) {
                firstId = id;
            } else {
                assertThat(id).as("ikinci çağrı yeni kayıt açmamalı").isEqualTo(firstId);
            }
        }

        var user = repository.findByKeycloakId(KEYCLOAK_ID).orElseThrow();
        assertThat(user.getUsername()).isEqualTo("me-test-muhasebe");
        assertThat(user.getLastLoginAt()).isNotNull();
    }

    @Test
    void me_tokensiz_401_doner() throws Exception {
        mvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized());
    }
}
