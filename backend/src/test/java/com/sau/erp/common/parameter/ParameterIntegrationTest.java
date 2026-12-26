package com.sau.erp.common.parameter;

import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Parametre Merkezi (PRM-01, PRM-02, BR-23). Veritabanı ortak olduğu için yalnızca ileri tarihli değer yazılır. */
class ParameterIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor YONETICI = user("prm-yonetici", "YONETICI");
    private static final RequestPostProcessor MUHASEBE = user("prm-muhasebe", "MUHASEBE");
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Istanbul"));

    @Autowired
    private ParameterService parameters;

    private ResultActions update(String key, String value, LocalDate from, RequestPostProcessor as) throws Exception {
        return mvc.perform(put("/api/v1/parameters/" + key).with(as).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("value", value, "validFrom", from.toString(), "note", "Test"))));
    }

    @Test
    void ileri_tarihli_deger_bugunu_ve_eski_belgeleri_etkilemez() throws Exception {
        LocalDate from = TODAY.plusDays(400);
        update("inbox.dueSoonDays", "5", from, YONETICI).andExpect(status().isOk());

        assertThat(parameters.get("inbox.dueSoonDays", null)).isNotEqualTo("5");
        assertThat(parameters.get("inbox.dueSoonDays", null, from.minusDays(1))).isNotEqualTo("5");
        assertThat(parameters.get("inbox.dueSoonDays", null, from)).isEqualTo("5");
        mvc.perform(get("/api/v1/parameters/inbox.dueSoonDays/history").with(MUHASEBE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].note", hasItem("Test")));
    }

    @Test
    void yalniz_yonetici_degistirir_tur_aralik_ve_gecmis_tarih_denetlenir() throws Exception {
        LocalDate later = TODAY.plusDays(500);
        update("inbox.dueSoonDays", "4", later, MUHASEBE).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/parameters").with(user("prm-depo", "DEPO"))).andExpect(status().isForbidden());

        update("inbox.dueSoonDays", "abc", later, YONETICI).andExpect(status().isBadRequest());
        update("inbox.commercialResponseDays", "0", later, YONETICI).andExpect(status().isBadRequest());
        update("invoice.defaultProfile", "EARSIVFATURA", later, YONETICI).andExpect(status().isBadRequest());
        update("reminder.dueDays", "1,x", later, YONETICI).andExpect(status().isBadRequest());
        update("inbox.dueSoonDays", "4", TODAY.minusDays(1), YONETICI).andExpect(status().isBadRequest());
        update("olmayan.anahtar", "1", later, YONETICI).andExpect(status().isNotFound());
    }
}
