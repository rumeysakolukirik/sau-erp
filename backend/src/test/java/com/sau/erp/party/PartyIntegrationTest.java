package com.sau.erp.party;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.audit.AuditLogRepository;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Cari modülü uçtan uca: gerçek PostgreSQL, Flyway şeması, güvenlik ve iş kuralları. */
class PartyIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("it-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor YONETICI = user("it-yonetici", "YONETICI");
    private static final RequestPostProcessor SATIS = user("it-satis", "SATIS");
    private static final RequestPostProcessor DEPO = user("it-depo", "DEPO");

    @Autowired AuditLogRepository auditLogRepository;

    private static Map<String, Object> corporate(String code, String role, String vkn) {
        Map<String, Object> m = new HashMap<>();
        m.put("code", code);
        m.put("partyRole", role);
        m.put("legalType", "CORPORATE");
        m.put("title", code + " Ticaret A.Ş.");
        m.put("taxId", vkn);
        m.put("taxOffice", "Sakarya");
        m.put("paymentTermDays", 30);
        m.put("addresses", List.of(Map.of("addressType", "BILLING", "addressLine", "Esentepe Kampüsü",
                "city", "Sakarya", "district", "Serdivan", "isDefault", true)));
        m.put("contacts", List.of(Map.of("fullName", "Ali Veli", "email", "ali@ornek.com")));
        return m;
    }

    private long create(Map<String, Object> body, RequestPostProcessor as) throws Exception {
        String res = mvc.perform(post("/api/v1/parties").with(as)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(body)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(res, "$.data.id")).longValue();
    }

    @Test
    void muhasebe_cari_olusturur_detayda_adres_iletisim_ve_sifir_bakiye_gorunur() throws Exception {
        long id = create(corporate("IT-C1", "CUSTOMER", "2222222224"), MUHASEBE);

        mvc.perform(get("/api/v1/parties/" + id).with(DEPO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayName").value("IT-C1 Ticaret A.Ş."))
                .andExpect(jsonPath("$.data.addresses", hasSize(1)))
                .andExpect(jsonPath("$.data.addresses[0].isDefault").value(true))
                .andExpect(jsonPath("$.data.contacts[0].fullName").value("Ali Veli"))
                .andExpect(jsonPath("$.data.balance").doesNotExist())        // BR-28: depo bakiye ve risk görmez
                .andExpect(jsonPath("$.data.riskLimit").doesNotExist())
                .andExpect(jsonPath("$.data.version").value(0));
        mvc.perform(get("/api/v1/parties/" + id).with(SATIS))
                .andExpect(jsonPath("$.data.balance.balance").value(0));

        mvc.perform(get("/api/v1/parties?q=it-c1").with(SATIS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[*].code", hasItem("IT-C1")));

        assertThat(auditLogRepository.findByEntityTypeAndEntityIdOrderByIdAsc("PARTY", id))
                .extracting(a -> a.getAction()).containsExactly("CREATE");
    }

    @Test
    void gecersiz_vkn_400_ve_alan_detayi_doner() throws Exception {
        mvc.perform(post("/api/v1/parties").with(MUHASEBE).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(corporate("IT-BAD", "CUSTOMER", "1234567891"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details[0].field").value("taxId"));
    }

    @Test
    void ayni_vkn_ile_ikinci_kayit_409_doner() throws Exception {
        create(corporate("IT-D1", "SUPPLIER", "3333333339"), MUHASEBE);

        mvc.perform(post("/api/v1/parties").with(MUHASEBE).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(corporate("IT-D2", "SUPPLIER", "3333333339"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFLICT"));
    }

    @Test
    void yetki_kurallari_depo_olusturamaz_satis_tedarikci_olusturamaz() throws Exception {
        mvc.perform(post("/api/v1/parties").with(DEPO).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(corporate("IT-Y1", "CUSTOMER", "4444444444"))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/parties").with(SATIS).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(corporate("IT-Y2", "SUPPLIER", "4444444444"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        // Satış müşteri kartı açabilir
        create(corporate("IT-Y3", "CUSTOMER", "4444444444"), SATIS);
    }

    @Test
    void acilis_ve_duzeltme_hareketi_ekstre_ve_bakiyeye_yansir() throws Exception {
        long id = create(corporate("IT-E1", "CUSTOMER", "5555555553"), MUHASEBE);

        mvc.perform(post("/api/v1/parties/" + id + "/transactions").with(MUHASEBE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("sourceType", "OPENING", "side", "DEBIT", "txnDate", "2027-01-05",
                                "amount", 1500, "description", "Açılış bakiyesi"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.debitTry").value(1500.0));

        mvc.perform(post("/api/v1/parties/" + id + "/transactions").with(MUHASEBE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("sourceType", "ADJUSTMENT", "side", "CREDIT", "txnDate", "2027-02-10",
                                "amount", 200.50, "description", "Fiyat farkı düzeltmesi"))))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/parties/" + id + "/statement?from=2027-02-01&to=2027-12-31").with(SATIS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.openingBalance").value(1500.0))
                .andExpect(jsonPath("$.data.lines", hasSize(1)))
                .andExpect(jsonPath("$.data.lines[0].credit").value(200.5))
                .andExpect(jsonPath("$.data.lines[0].balance").value(1299.5))
                .andExpect(jsonPath("$.data.closingBalance").value(1299.5));

        mvc.perform(get("/api/v1/parties/" + id).with(MUHASEBE))
                .andExpect(jsonPath("$.data.balance.balance").value(1299.5));
    }

    @Test
    void elle_fatura_hareketi_girilemez_ve_depo_hareket_giremez() throws Exception {
        long id = create(corporate("IT-E2", "CUSTOMER", "6666666667"), MUHASEBE);
        var body = Map.of("sourceType", "SALES_INVOICE", "side", "DEBIT", "txnDate", "2027-01-05",
                "amount", 100, "description", "Elle fatura");

        mvc.perform(post("/api/v1/parties/" + id + "/transactions").with(MUHASEBE)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("sourceType"));

        mvc.perform(post("/api/v1/parties/" + id + "/transactions").with(DEPO)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(body)))
                .andExpect(status().isForbidden());
    }

    @Test
    void guncelleme_eski_surumle_409_risk_limiti_yalnizca_yonetici_ve_denetim_kaydi() throws Exception {
        long id = create(corporate("IT-U1", "CUSTOMER", "7777777770"), MUHASEBE);

        Map<String, Object> update = corporate("IT-U1", "BOTH", "7777777770");
        update.put("version", 0);
        update.put("title", "IT-U1 Yeni Unvan Ltd.");
        mvc.perform(put("/api/v1/parties/" + id).with(MUHASEBE)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(update)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.partyRole").value("BOTH"))
                .andExpect(jsonPath("$.data.addresses", hasSize(1)));

        // Aynı (artık eski) sürümle ikinci güncelleme
        mvc.perform(put("/api/v1/parties/" + id).with(MUHASEBE)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(update)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONCURRENT_UPDATE"));

        String current = mvc.perform(get("/api/v1/parties/" + id).with(MUHASEBE))
                .andReturn().getResponse().getContentAsString();
        int version = JsonPath.read(current, "$.data.version");
        update.put("version", version);
        update.put("riskLimit", 50000);

        mvc.perform(put("/api/v1/parties/" + id).with(MUHASEBE)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(update)))
                .andExpect(status().isForbidden());

        mvc.perform(put("/api/v1/parties/" + id).with(YONETICI)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(update)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.riskLimit").value(50000.0))
                .andExpect(jsonPath("$.data.balance.availableRisk").value(50000.0));

        assertThat(auditLogRepository.findByEntityTypeAndEntityIdOrderByIdAsc("PARTY", id))
                .extracting(a -> a.getAction())
                .contains("CREATE", "UPDATE", "RISK_LIMIT_CHANGE");
    }

    @Test
    void efatura_sorgusu_mukellefi_isaretler_ve_pasif_cariye_hareket_girilemez() throws Exception {
        long registered = create(corporate("IT-F1", "CUSTOMER", "1234567890"), MUHASEBE);
        long notRegistered = create(corporate("IT-F2", "CUSTOMER", "8888888889"), MUHASEBE);

        mvc.perform(post("/api/v1/parties/" + registered + "/e-invoice-check").with(SATIS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registered").value(true))
                .andExpect(jsonPath("$.data.alias").value("urn:mail:defaultpk@vkn1234567890.mock"));
        mvc.perform(post("/api/v1/parties/" + notRegistered + "/e-invoice-check").with(SATIS))
                .andExpect(jsonPath("$.data.registered").value(false));
        mvc.perform(get("/api/v1/parties/" + registered).with(SATIS))
                .andExpect(jsonPath("$.data.eInvoiceRegistered").value(true));

        mvc.perform(post("/api/v1/parties/" + notRegistered + "/deactivate").with(MUHASEBE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false));
        mvc.perform(post("/api/v1/parties/" + notRegistered + "/transactions").with(MUHASEBE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("sourceType", "OPENING", "side", "DEBIT", "txnDate", "2027-01-05",
                                "amount", 10, "description", "x"))))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void gercek_kisi_tckn_ile_olusturulur() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("code", "IT-K1");
        body.put("partyRole", "CUSTOMER");
        body.put("legalType", "INDIVIDUAL");
        body.put("firstName", "Ayşe");
        body.put("lastName", "Yılmaz");
        body.put("taxId", "10000000146");
        long id = create(body, SATIS);

        mvc.perform(get("/api/v1/parties/" + id).with(SATIS))
                .andExpect(jsonPath("$.data.displayName").value("Ayşe Yılmaz"))
                .andExpect(jsonPath("$.data.title").doesNotExist());
    }
}
