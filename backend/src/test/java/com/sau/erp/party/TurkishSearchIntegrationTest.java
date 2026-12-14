package com.sau.erp.party;

import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Büyük harfle kaydedilmiş Türkçe unvanlar her yazımla bulunmalı (I/ı/İ/i farkı, joker karakterler). */
class TurkishSearchIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("ts-muhasebe", "MUHASEBE");

    @Test
    void buyuk_harfli_unvan_kucuk_ve_turkce_yazimla_bulunur() throws Exception {
        mvc.perform(post("/api/v1/parties").with(MUHASEBE).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("code", "TS-001", "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                                "title", "KIRTASİYE DÜNYASI IŞIK A.Ş.", "taxId", "8050100029"))))
                .andExpect(status().isCreated());
        for (String q : new String[]{"kırtasiye", "Kirtasiye", "KIRTASIYE", "ışık", "işik", "dünyası ışık"}) {
            mvc.perform(get("/api/v1/parties").param("q", q).with(MUHASEBE))
                    .andExpect(jsonPath("$.data.items[?(@.code == 'TS-001')]", hasSize(1)));
        }
        // "%" artık her şeyi bulan joker değil
        mvc.perform(get("/api/v1/parties").param("q", "%").with(MUHASEBE))
                .andExpect(jsonPath("$.data.items", hasSize(0)));
    }
}
