package com.sau.erp.definition;

import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.security.SecurityConfig;
import com.sau.erp.definition.dto.UnitDto;
import com.sau.erp.definition.service.DefinitionService;
import com.sau.erp.definition.web.DefinitionController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Web katmanı testi: standart yanıt formatı, hata eşlemesi, requestId ve yetki kontrolü. */
@WebMvcTest(DefinitionController.class)
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class DefinitionControllerTest {

    @Autowired MockMvc mvc;

    @MockitoBean DefinitionService service;

    private static JwtRequestPostProcessor satisKullanicisi() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_SATIS"));
    }

    @Test
    void basarili_yanit_standart_zarf_icinde_doner() throws Exception {
        when(service.getUnit(1L)).thenReturn(new UnitDto(1L, "ADET", "Adet", "C62", true, 0));

        mvc.perform(get("/api/v1/definitions/units/1").with(satisKullanicisi()))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.code").value("ADET"))
                .andExpect(jsonPath("$.requestId").isNotEmpty())
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void bulunamayan_kayit_404_ve_NOT_FOUND_doner() throws Exception {
        when(service.getUnit(99L)).thenThrow(new NotFoundException("Birim", 99L));

        mvc.perform(get("/api/v1/definitions/units/99").with(satisKullanicisi()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void hatali_parametre_400_ve_BAD_REQUEST_doner() throws Exception {
        mvc.perform(get("/api/v1/definitions/units/abc").with(satisKullanicisi()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("BAD_REQUEST"));
    }

    @Test
    void gecerli_X_Request_Id_basligi_aynen_geri_doner() throws Exception {
        when(service.getUnit(1L)).thenReturn(new UnitDto(1L, "ADET", "Adet", "C62", true, 0));

        mvc.perform(get("/api/v1/definitions/units/1").with(satisKullanicisi())
                        .header("X-Request-Id", "test-istek-12345"))
                .andExpect(header().string("X-Request-Id", "test-istek-12345"))
                .andExpect(jsonPath("$.requestId").value("test-istek-12345"));
    }

    @Test
    void token_yoksa_401_ve_UNAUTHORIZED_doner() throws Exception {
        mvc.perform(get("/api/v1/definitions/units"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.requestId").isNotEmpty());
    }

    @Test
    void uygulama_rolu_olmayan_kullanici_403_ve_FORBIDDEN_alir() throws Exception {
        mvc.perform(get("/api/v1/definitions/units")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_offline_access"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }
}
