package com.sau.erp.party;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Hata avı 2026-12-20 (cari): döviz cinsinden müşteri çeki.
 * Çek riski (BR-16) ve karşılıksız çekin cari borcu TL karşılığıyla (tahsilattaki kurla) hesaplanmalı;
 * önceden döviz tutarı doğrudan TL gibi toplanıyordu.
 */
class ChequeCurrencyRiskIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("ck-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor YONETICI = user("ck-yonetici", "YONETICI");

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(url).with(as)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private long customer(String code, String vkn, Integer riskLimit) throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("code", code);
        m.put("partyRole", "CUSTOMER");
        m.put("legalType", "CORPORATE");
        m.put("title", code + " Dış Ticaret A.Ş.");
        m.put("taxId", vkn);
        if (riskLimit != null) m.put("riskLimit", riskLimit);
        String res = body(post("/api/v1/parties", m, YONETICI).andExpect(status().isCreated()));
        return ((Number) JsonPath.read(res, "$.data.id")).longValue();
    }

    /** 1.000 USD'lik müşteri çeki, kur 35 → 35.000 TL. */
    private long usdCheque(long partyId, String serial) throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("direction", "COLLECTION");
        m.put("method", "CHEQUE");
        m.put("partyId", partyId);
        m.put("paymentDate", LocalDate.now().toString());
        m.put("amount", 1000);
        m.put("currencyCode", "USD");
        m.put("exchangeRate", 35);
        m.put("document", Map.of("serialNo", serial, "bankName", "Ziraat",
                "dueDate", LocalDate.now().plusDays(30).toString()));
        String res = body(post("/api/v1/payments", m, MUHASEBE).andExpect(status().isCreated()));
        return ((Number) JsonPath.read(res, "$.data.chequeId")).longValue();
    }

    private double num(String json, String path) {
        return ((Number) JsonPath.read(json, path)).doubleValue();
    }

    @Test
    void doviz_cekinin_riski_tl_karsiligiyla_hesaplanir_ve_limit_asimini_gosterir() throws Exception {
        long party = customer("CK-DVZ1", "7312050014", 10_000);
        usdCheque(party, "CK-DVZ1-1");

        String detail = body(mvc.perform(get("/api/v1/parties/" + party).with(MUHASEBE)).andExpect(status().isOk()));
        assertThat(num(detail, "$.data.balance.balance")).isEqualTo(-35_000.0);
        // Önceden 1000 (USD tutarı TL sayılıyordu) ve limit aşılmamış görünüyordu
        assertThat(num(detail, "$.data.balance.chequeRisk")).isEqualTo(35_000.0);
        assertThat((Boolean) JsonPath.read(detail, "$.data.balance.riskExceeded")).isTrue();
    }

    @Test
    void karsiliksiz_doviz_ceki_cariyi_tahsilattaki_kurla_yeniden_borclandirir() throws Exception {
        long party = customer("CK-DVZ2", "7312060013", null);
        long cheque = usdCheque(party, "CK-DVZ2-1");

        post("/api/v1/cheques/" + cheque + "/bounce", Map.of("note", "Karşılıksız"), MUHASEBE)
                .andExpect(status().isOk());

        String detail = body(mvc.perform(get("/api/v1/parties/" + party).with(MUHASEBE)).andExpect(status().isOk()));
        // Tahsilat −35.000 TL, karşılıksız +35.000 TL → bakiye sıfır (önceden −34.000 kalıyordu)
        assertThat(num(detail, "$.data.balance.balance")).isEqualTo(0.0);
        assertThat(num(detail, "$.data.balance.chequeRisk")).isEqualTo(0.0);
    }
}
