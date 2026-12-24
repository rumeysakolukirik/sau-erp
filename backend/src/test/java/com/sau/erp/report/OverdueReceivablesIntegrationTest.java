package com.sau.erp.report;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Panodaki "vadesi geçmiş alacak" her carinin kendi bakiyesiyle sınırlıdır. Pano geneldir, bu yüzden farka bakılır. */
class OverdueReceivablesIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("od-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor YONETICI = user("od-yonetici", "YONETICI");

    private ResultActions post(String url, Object body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(url).with(MUHASEBE)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body))).andExpect(status().isCreated());
    }

    private static long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.data.id")).longValue();
    }

    private long customer(String code, String taxId) throws Exception {
        return id(post("/api/v1/parties", Map.of("code", code, "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                "title", "Vade " + code, "taxId", taxId)));
    }

    private double overdue() throws Exception {
        String body = mvc.perform(get("/api/v1/reports/dashboard").with(MUHASEBE)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.data.overdueReceivables")).doubleValue();
    }

    @Test
    void borcunu_odeyen_carinin_acilisi_baskasinin_alacagi_yuzunden_gecikmis_gorunmez() throws Exception {
        long paying = customer("OD-ODEYEN", "8050200016");
        customer("OD-VADESIZ", "8050200024");
        long cash = id(post("/api/v1/treasury-accounts", Map.of("code", "OD-KASA", "name", "Vade Kasası", "accountType", "CASH")));
        double before = overdue();

        String openings = """
                cari_kod;tarih;vade;borc
                OD-ODEYEN;01.01.2020;31.01.2020;1000,00
                OD-VADESIZ;01.01.2020;31.12.2099;5000,00
                """;
        mvc.perform(multipart("/api/v1/migration/PARTY_OPENING")
                        .file(new MockMultipartFile("file", "acilis.csv", "text/csv", openings.getBytes(StandardCharsets.UTF_8)))
                        .param("dryRun", "false").with(YONETICI))
                .andExpect(jsonPath("$.data.status").value("IMPORTED"));
        assertThat(overdue() - before).isCloseTo(1000.0, within(0.01));

        post("/api/v1/payments", Map.of("direction", "COLLECTION", "method", "CASH", "partyId", paying, "accountId", cash,
                "paymentDate", LocalDate.now(ZoneId.of("Europe/Istanbul")).toString(), "amount", 1000));
        assertThat(overdue() - before).isCloseTo(0.0, within(0.01));
    }
}
