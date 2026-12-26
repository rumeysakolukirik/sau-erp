package com.sau.erp.invoice;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.integrator.MockIntegratorFault;
import com.sau.erp.common.integrator.MockIntegratorFault.Kind;
import com.sau.erp.party.einvoice.TaxpayerStatusService.TaxpayerStatus;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Mükellef sorgusuna yanıt gelmezse alıcı "mükellef değil" sayılmaz, e-Arşiv kesilmez (BR-06, ENT-04). */
class TaxpayerStatusIntegrationTest extends IntegrationTestBase {

    /** application-test.yml'deki sahte listede e-Fatura mükellefi; bu numarayı başka test kullanmaz. */
    private static final String REGISTERED = "6401517291";
    private static final RequestPostProcessor MUHASEBE = user("mk-muhasebe", "MUHASEBE");

    @Autowired MockIntegratorFault fault;
    @Autowired PartyService parties;
    @Autowired JdbcTemplate jdbc;

    @AfterEach
    void arizayi_kaldir() {
        fault.set(Kind.NONE);
    }

    @ParameterizedTest
    @EnumSource(value = Kind.class, names = "NONE", mode = EnumSource.Mode.EXCLUDE)
    void sorgu_yanitsiz_kalirsa_fatura_taslak_kalir_e_arsive_dusmez(Kind kind) throws Exception {
        long party = registeredParty();
        post("/api/v1/parties/" + party + "/e-invoice-check", null)
                .andExpect(jsonPath("$.data.registered").value(true));
        long invoice = draft(party);

        fault.set(kind);
        approve(invoice).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("sorgulanamadı")));

        mvc.perform(get("/api/v1/invoices/" + invoice).with(MUHASEBE))
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.invoiceNo").doesNotExist())
                .andExpect(jsonPath("$.data.documentKind").doesNotExist());
        // Karttaki önceki sonuç "mükellef değil"e çevrilmez
        mvc.perform(get("/api/v1/parties/" + party).with(MUHASEBE))
                .andExpect(jsonPath("$.data.eInvoiceRegistered").value(true));

        fault.set(Kind.NONE);
        approve(invoice).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.documentKind").value("E_INVOICE"));
    }

    @Test
    void cari_kartindaki_sorgu_dugmesi_de_ulasilamadi_der() throws Exception {
        long party = registeredParty();
        fault.set(Kind.OFFLINE);
        post("/api/v1/parties/" + party + "/e-invoice-check", null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("ENT-04")));
    }

    @Test
    void sorgu_surerken_vergi_numarasi_degisirse_sonuc_yazilmaz() throws Exception {
        long party = registeredParty();
        var stale = new TaxpayerStatus(party, "1111111114", false, null, Instant.now());
        assertThatThrownBy(() -> parties.recordEInvoiceStatus(stale)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("bu sırada değişti");
    }

    // ------------------------------------------------------------------ yardımcılar

    private ResultActions post(String url, Object body) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(MUHASEBE);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private ResultActions approve(long invoice) throws Exception {
        return post("/api/v1/invoices/" + invoice + "/approve", null);
    }

    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
                "$.data.id")).longValue();
    }

    private long registeredParty() throws Exception {
        List<Long> existing = jdbc.queryForList("select id from party where tax_id = ?", Long.class, REGISTERED);
        return !existing.isEmpty() ? existing.get(0) : id(post("/api/v1/parties", Map.of("code", "MK-1",
                "partyRole", "CUSTOMER", "legalType", "CORPORATE", "title", "Mükellef deneme", "taxId", REGISTERED,
                "taxOffice", "Sakarya", "addresses", List.of(Map.of("addressType", "BILLING", "addressLine",
                        "Çark Caddesi 1", "city", "Sakarya", "isDefault", true)))));
    }

    private long draft(long party) throws Exception {
        long unit = jdbc.queryForObject("select id from unit where code = 'ADET'", Long.class);
        return id(post("/api/v1/invoices", Map.of("partyId", party, "issueDate", "2107-03-01", "lines",
                List.of(Map.of("description", "Danışmanlık", "quantity", 1, "unitId", unit, "unitPrice", 100,
                        "vatRate", 20)))));
    }
}
