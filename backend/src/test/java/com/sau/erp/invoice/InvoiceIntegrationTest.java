package com.sau.erp.invoice;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Satış faturası uçtan uca (gerçek PostgreSQL). Her test kendi yılını kullanır: fatura serileri
 * önek+yıl bazında olduğu için testlerin çalışma sırası tarih kuralını (BR-04) etkilemez.
 */
class InvoiceIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor SATIS = user("inv-satis", "SATIS");
    private static final RequestPostProcessor MUHASEBE = user("inv-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor DEPO = user("inv-depo", "DEPO");
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    private JdbcTemplate jdbc;

    private long adetId;
    private long kdv20Id;
    private long warehouse;
    private long product;

    @BeforeEach
    void setUp() throws Exception {
        int n = SEQ.incrementAndGet();
        String units = body(mvc.perform(get("/api/v1/definitions/units").with(DEPO)));
        adetId = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        String vats = body(mvc.perform(get("/api/v1/definitions/vat-rates").with(DEPO)));
        kdv20Id = ((Number) JsonPath.<List<Object>>read(vats, "$.data[?(@.name == 'KDV %20')].id").get(0)).longValue();
        warehouse = id(post("/api/v1/warehouses", Map.of("code", "INV-W" + n, "name", "Fatura deposu " + n), DEPO));
        product = id(post("/api/v1/products", Map.of("code", "INV-P" + n, "name", "Fatura ürünü " + n,
                "productType", "GOODS", "unitId", adetId, "vatRateId", kdv20Id, "salesPrice", 100), DEPO));
        post("/api/v1/stock/movements", Map.of("productId", product, "warehouseId", warehouse, "movementType", "OPENING",
                "movementDate", "2027-01-01", "quantity", 50, "description", "Açılış"), DEPO)
                .andExpect(status().isCreated());
    }

    // ------------------------------------------------------------------ yardımcılar

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).with(as)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r), "$.data.id")).longValue();
    }

    private long customer(String code, String vkn) throws Exception {
        return id(post("/api/v1/parties", Map.of("code", code, "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                "title", code + " A.Ş.", "taxId", vkn, "taxOffice", "Sakarya",
                "addresses", List.of(Map.of("addressType", "BILLING", "addressLine", "Çark Caddesi 1",
                        "city", "Sakarya", "isDefault", true))), MUHASEBE).andExpect(status().isCreated()));
    }

    private long draft(long partyId, String date, double qty, String profile) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("partyId", partyId);
        body.put("issueDate", date);
        body.put("warehouseId", warehouse);
        if (profile != null) body.put("profile", profile);
        body.put("lines", List.of(Map.of("productId", product, "quantity", qty, "discountRate", 10)));
        return id(post("/api/v1/invoices", body, SATIS).andExpect(status().isCreated()));
    }

    private ResultActions action(long invoiceId, String action) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/invoices/" + invoiceId + "/" + action).with(MUHASEBE));
    }

    private double stock() throws Exception {
        String res = body(mvc.perform(get("/api/v1/stock/balances?productId=" + product + "&warehouseId=" + warehouse).with(DEPO)));
        List<Number> q = JsonPath.read(res, "$.data[*].quantity");
        return q.isEmpty() ? 0 : q.get(0).doubleValue();
    }

    private double balance(long partyId) throws Exception {
        return ((Number) JsonPath.read(body(mvc.perform(get("/api/v1/parties/" + partyId).with(MUHASEBE))),
                "$.data.balance.balance")).doubleValue();
    }

    // ------------------------------------------------------------------ testler

    @Test
    void efatura_mukellefine_temel_fatura_onay_gonderim_teslim_ve_iptal_yasagi() throws Exception {
        long c = customer("INV-EF", "2468135797");
        long inv = draft(c, "2041-03-01", 2, null);

        mvc.perform(get("/api/v1/invoices/" + inv).with(SATIS))
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.lineExtensionAmount").value(200.0))
                .andExpect(jsonPath("$.data.discountTotal").value(20.0))
                .andExpect(jsonPath("$.data.vatTotal").value(36.0))
                .andExpect(jsonPath("$.data.payableAmount").value(216.0))
                .andExpect(jsonPath("$.data.invoiceNo").doesNotExist());

        action(inv, "approve")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.documentKind").value("E_INVOICE"))
                .andExpect(jsonPath("$.data.profile").value("TEMELFATURA"))
                .andExpect(jsonPath("$.data.invoiceNo", matchesPattern("ERP2041\\d{9}")))
                .andExpect(jsonPath("$.data.ettn").isNotEmpty());
        assertThat(stock()).isEqualTo(48.0);
        assertThat(balance(c)).isEqualTo(216.0);

        mvc.perform(get("/api/v1/invoices/" + inv + "/ubl").with(SATIS))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<cbc:ProfileID>TEMELFATURA</cbc:ProfileID>")))
                .andExpect(content().string(containsString("2468135797")));

        action(inv, "send").andExpect(jsonPath("$.data.status").value("SENT"))
                .andExpect(jsonPath("$.data.submissions", hasSize(1)))
                .andExpect(jsonPath("$.data.submissions[0].status").value("SUCCESS"));
        action(inv, "refresh-status").andExpect(jsonPath("$.data.status").value("DELIVERED"));

        // Alıcıya iletilmiş e-Fatura iptal edilemez
        action(inv, "cancel").andExpect(status().isUnprocessableEntity());
        // Onaylı fatura düzenlenemez
        mvc.perform(get("/api/v1/invoices/" + inv).with(SATIS))
                .andExpect(jsonPath("$.data.history", hasSize(3)));
    }

    @Test
    void mukellef_olmayana_earsiv_kesilir_iptalde_stok_ve_cari_geri_alinir() throws Exception {
        long c = customer("INV-EA", "1928374655");
        long inv = draft(c, "2042-03-01", 5, "TICARIFATURA");

        action(inv, "approve")
                .andExpect(jsonPath("$.data.documentKind").value("E_ARCHIVE"))
                .andExpect(jsonPath("$.data.profile").value("EARSIVFATURA"))
                .andExpect(jsonPath("$.data.invoiceNo", matchesPattern("EAR2042\\d{9}")));
        assertThat(stock()).isEqualTo(45.0);
        assertThat(balance(c)).isEqualTo(540.0);   // 5×100 −%10 = 450 + KDV 90

        action(inv, "send").andExpect(jsonPath("$.data.status").value("SENT"));
        action(inv, "cancel")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        assertThat(stock()).isEqualTo(50.0);
        assertThat(balance(c)).isEqualTo(0.0);
    }

    @Test
    void ticari_fatura_alici_reddederse_ters_kayit_yapilir() throws Exception {
        long c = customer("INV-TF", "3692581472");
        long inv = draft(c, "2043-03-01", 3, "TICARIFATURA");

        action(inv, "approve").andExpect(jsonPath("$.data.profile").value("TICARIFATURA"));
        action(inv, "send");
        action(inv, "refresh-status").andExpect(jsonPath("$.data.status").value("DELIVERED"));
        assertThat(stock()).isEqualTo(47.0);

        post("/api/v1/invoices/" + inv + "/receiver-response", Map.of("accepted", false), MUHASEBE)
                .andExpect(status().isBadRequest());
        post("/api/v1/invoices/" + inv + "/receiver-response", Map.of("accepted", false, "reason", "Fiyat hatalı"), MUHASEBE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));
        assertThat(stock()).isEqualTo(50.0);
        assertThat(balance(c)).isEqualTo(0.0);
    }

    /** Hata avı 2027-01-02: iadesi olan ticari faturayı alıcı reddedince stok ve cari ikinci kez geri alınıyordu. */
    @Test
    void iadesi_olan_ticari_fatura_reddedilince_stok_ve_cari_iki_kez_geri_alinmaz() throws Exception {
        long c = customer("INV-TF2", "8460123030");
        long inv = draft(c, "2121-03-01", 3, "TICARIFATURA");
        long lineId = ((Number) JsonPath.read(body(action(inv, "approve")), "$.data.lines[0].id")).longValue();
        action(inv, "send");
        action(inv, "refresh-status").andExpect(jsonPath("$.data.status").value("DELIVERED"));
        long ret = id(post("/api/v1/invoices/" + inv + "/returns", Map.of("issueDate", "2121-03-05",
                "lines", List.of(Map.of("originalLineId", lineId, "quantity", 3))), SATIS).andExpect(status().isCreated()));
        action(ret, "approve").andExpect(jsonPath("$.data.status").value("APPROVED"));
        assertThat(stock()).isEqualTo(50.0);
        assertThat(balance(c)).isEqualTo(0.0);

        Map<String, Object> reject = Map.of("accepted", false, "reason", "Mal iade edildi");
        post("/api/v1/invoices/" + inv + "/receiver-response", reject, MUHASEBE)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("iade")));
        assertThat(stock()).isEqualTo(50.0);
        assertThat(balance(c)).isEqualTo(0.0);

        action(ret, "cancel").andExpect(jsonPath("$.data.status").value("CANCELLED"));
        post("/api/v1/invoices/" + inv + "/receiver-response", reject, MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("REJECTED"));
        assertThat(stock()).isEqualTo(50.0);
        assertThat(balance(c)).isEqualTo(0.0);
    }

    @Test
    void gonderim_hatasi_error_durumuna_duser_ve_yeniden_gonderilebilir() throws Exception {
        long c = customer("INV-ERR", "1357924685");   // mock entegratör bu alıcıda hata verir
        long inv = draft(c, "2044-03-01", 1, null);
        action(inv, "approve");

        action(inv, "send").andExpect(jsonPath("$.data.status").value("ERROR"))
                .andExpect(jsonPath("$.data.submissions[0].responseCode").value("1163"));
        action(inv, "send").andExpect(jsonPath("$.data.status").value("ERROR"))
                .andExpect(jsonPath("$.data.submissions", hasSize(2)))
                .andExpect(jsonPath("$.data.submissions[1].attemptNo").value(2));
        // Hata almış (gönderilmemiş) fatura iptal edilebilir
        action(inv, "cancel").andExpect(jsonPath("$.data.status").value("CANCELLED"));
    }

    @Test
    void iade_faturasi_stok_girisi_ve_cari_alacak_uretir_miktari_asamaz() throws Exception {
        long c = customer("INV-IA", "9182736458");
        long inv = draft(c, "2045-03-01", 3, null);
        String approved = body(action(inv, "approve"));
        long lineId = ((Number) JsonPath.read(approved, "$.data.lines[0].id")).longValue();
        assertThat(stock()).isEqualTo(47.0);

        post("/api/v1/invoices/" + inv + "/returns", Map.of("issueDate", "2045-03-05",
                "lines", List.of(Map.of("originalLineId", lineId, "quantity", 4))), SATIS)
                .andExpect(status().isBadRequest());

        long ret = id(post("/api/v1/invoices/" + inv + "/returns", Map.of("issueDate", "2045-03-05",
                "lines", List.of(Map.of("originalLineId", lineId, "quantity", 1))), SATIS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.invoiceType").value("IADE"))
                .andExpect(jsonPath("$.data.payableAmount").value(108.0)));
        action(ret, "approve").andExpect(jsonPath("$.data.status").value("APPROVED"));

        assertThat(stock()).isEqualTo(48.0);
        assertThat(balance(c)).isEqualTo(324.0 - 108.0);
        mvc.perform(get("/api/v1/invoices/" + ret + "/ubl").with(SATIS))
                .andExpect(content().string(containsString("<cbc:DocumentTypeCode>IADE</cbc:DocumentTypeCode>")));

        // Kalan iade edilebilir miktar 2
        post("/api/v1/invoices/" + inv + "/returns", Map.of("issueDate", "2045-03-06",
                "lines", List.of(Map.of("originalLineId", lineId, "quantity", 3))), SATIS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message", containsString("2")));
    }

    /**
     * Hata avı 2026-12-16: aynı orijinal satır iade talebinde iki kez yazılınca her satır tek başına
     * kontrol edildiği için toplam iade, satılan miktarı aşabiliyordu (3 satılıp 2+2 = 4 iade).
     */
    @Test
    void ayni_satir_iade_talebinde_tekrarlaninca_toplam_miktar_asilamaz() throws Exception {
        long c = customer("INV-IA2", "4829157365");
        long inv = draft(c, "2049-03-01", 3, null);
        String approved = body(action(inv, "approve"));
        long lineId = ((Number) JsonPath.read(approved, "$.data.lines[0].id")).longValue();
        assertThat(stock()).isEqualTo(47.0);

        post("/api/v1/invoices/" + inv + "/returns", Map.of("issueDate", "2049-03-05",
                "lines", List.of(Map.of("originalLineId", lineId, "quantity", 2),
                        Map.of("originalLineId", lineId, "quantity", 2))), SATIS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("lines[1].quantity"))
                .andExpect(jsonPath("$.error.details[0].message", containsString("1")));

        // Toplamı satılan miktarı aşmayan bölünmüş iade kabul edilir ve onaylanır
        long ret = id(post("/api/v1/invoices/" + inv + "/returns", Map.of("issueDate", "2049-03-05",
                "lines", List.of(Map.of("originalLineId", lineId, "quantity", 2),
                        Map.of("originalLineId", lineId, "quantity", 1))), SATIS)
                .andExpect(status().isCreated()));
        action(ret, "approve").andExpect(jsonPath("$.data.status").value("APPROVED"));
        assertThat(stock()).isEqualTo(50.0);
        assertThat(balance(c)).isEqualTo(0.0);

        // Hata avı 2026-12-16: iadesi olan e-Arşiv faturası iptal edilirse stok/cari iki kez geri alınıyordu (stok 53)
        action(inv, "cancel")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("iade")));
        assertThat(stock()).isEqualTo(50.0);
        assertThat(balance(c)).isEqualTo(0.0);

        // Önce iade iptal edilirse asıl fatura iptal edilebilir; sonuç yine açılış durumu
        action(ret, "cancel").andExpect(jsonPath("$.data.status").value("CANCELLED"));
        assertThat(stock()).isEqualTo(47.0);
        action(inv, "cancel").andExpect(jsonPath("$.data.status").value("CANCELLED"));
        assertThat(stock()).isEqualTo(50.0);
        assertThat(balance(c)).isEqualTo(0.0);
    }

    @Test
    void irsaliyeden_fatura_stoku_tekrar_dusmez_ve_irsaliyeyi_faturalandi_yapar() throws Exception {
        long c = customer("INV-IR", "5647382912");
        long despatch = id(post("/api/v1/despatches", Map.of("direction", "OUT", "partyId", c, "warehouseId", warehouse,
                "despatchDate", "2046-03-01", "lines", List.of(Map.of("productId", product, "quantity", 4))), DEPO));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/despatches/" + despatch + "/approve").with(DEPO)).andExpect(status().isOk());
        assertThat(stock()).isEqualTo(46.0);

        long inv = id(post("/api/v1/invoices/from-despatches", Map.of("despatchIds", List.of(despatch),
                "issueDate", "2046-03-02"), SATIS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.lines[0].despatchLineId").isNumber())
                .andExpect(jsonPath("$.data.lines[0].quantity").value(4.0)));

        // Hata avı 2026-12-16: irsaliyeden gelen taslakta cari değiştirilemez (A'ya teslim edilen mal B'ye faturalanmasın)
        String draftJson = body(mvc.perform(get("/api/v1/invoices/" + inv).with(SATIS)));
        long other = customer("INV-IR2", "7391045287");
        Map<String, Object> changed = new HashMap<>();
        changed.put("partyId", other);
        changed.put("issueDate", "2046-03-02");
        changed.put("version", JsonPath.read(draftJson, "$.data.version"));
        changed.put("lines", List.of(Map.of("productId", product, "quantity", 4,
                "despatchLineId", JsonPath.read(draftJson, "$.data.lines[0].despatchLineId"))));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/invoices/" + inv)
                        .with(SATIS).contentType(MediaType.APPLICATION_JSON).content(toJson(changed)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("partyId"));

        action(inv, "approve").andExpect(status().isOk());
        assertThat(stock()).as("irsaliyede düşen stok faturada tekrar düşmez").isEqualTo(46.0);
        mvc.perform(get("/api/v1/despatches/" + despatch).with(DEPO))
                .andExpect(jsonPath("$.data.status").value("INVOICED"))
                .andExpect(jsonPath("$.data.lines[0].invoicedQuantity").value(4.0));

        // Faturalanmış irsaliye tekrar faturaya aktarılamaz
        post("/api/v1/invoices/from-despatches", Map.of("despatchIds", List.of(despatch)), SATIS)
                .andExpect(status().isUnprocessableEntity());

        // Fatura iptali irsaliyeyi tekrar faturalanabilir yapar; stok yine değişmez
        action(inv, "cancel").andExpect(jsonPath("$.data.status").value("CANCELLED"));
        mvc.perform(get("/api/v1/despatches/" + despatch).with(DEPO))
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.lines[0].invoicedQuantity").value(0.0));
        assertThat(stock()).isEqualTo(46.0);
    }

    @Test
    void seri_icinde_onceki_tarihli_fatura_onaylanamaz_ve_yetersiz_stok() throws Exception {
        long c = customer("INV-BR", "1020304052");
        long first = draft(c, "2047-06-01", 1, null);
        action(first, "approve").andExpect(status().isOk());

        long earlier = draft(c, "2047-05-01", 1, null);
        action(earlier, "approve")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("BR-04")));

        long tooMany = draft(c, "2047-06-02", 1000, null);
        action(tooMany, "approve")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("Yetersiz stok")));
    }

    @Test
    void yetkiler_ve_dogrulama() throws Exception {
        long c = customer("INV-YT", "3141592650");
        // DEPO fatura göremez; SATIS onaylayamaz
        mvc.perform(get("/api/v1/invoices").with(DEPO)).andExpect(status().isForbidden());
        long inv = draft(c, "2048-01-10", 1, null);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/invoices/" + inv + "/approve").with(SATIS)).andExpect(status().isForbidden());

        // Serbest satırda birim/fiyat/KDV zorunlu; tevkifat yalnızca TEVKIFAT tipinde
        post("/api/v1/invoices", Map.of("partyId", c, "issueDate", "2048-01-10",
                "lines", List.of(Map.of("description", "Danışmanlık", "quantity", 1))), SATIS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[*].field", org.hamcrest.Matchers.hasItems("lines[0].unitId",
                        "lines[0].unitPrice", "lines[0].vatRate")));
        post("/api/v1/invoices", Map.of("partyId", c, "issueDate", "2048-01-10",
                "lines", List.of(Map.of("productId", product, "quantity", 1, "withholdingCode", "602",
                        "withholdingRate", 50))), SATIS)
                .andExpect(status().isBadRequest());

        // Tevkifatlı fatura: KDV'nin %50'si ödenecekten düşer
        post("/api/v1/invoices", Map.of("partyId", c, "issueDate", "2048-01-10", "invoiceType", "TEVKIFAT",
                "lines", List.of(Map.of("description", "Temizlik hizmeti", "quantity", 1, "unitId", adetId,
                        "unitPrice", 1000, "vatRate", 20, "withholdingCode", "602", "withholdingRate", 50))), SATIS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.withholdingTotal").value(100.0))
                .andExpect(jsonPath("$.data.payableAmount").value(1100.0));
    }

    /** BR-26: limit üstü faturayı hazırlayan onaylayamaz; başka bir yetkili onaylar. */
    @Test
    void limit_ustu_faturayi_hazirlayan_onaylayamaz() throws Exception {
        long c = customer("INV-BR26", "7123450014");
        Map<String, Object> body = new HashMap<>();
        body.put("partyId", c);
        body.put("issueDate", "2093-03-01");
        body.put("warehouseId", warehouse);
        body.put("lines", List.of(Map.of("productId", product, "quantity", 1, "unitPrice", 60000)));
        long inv = id(post("/api/v1/invoices", body, MUHASEBE).andExpect(status().isCreated()));

        action(inv, "approve").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.message", containsString("BR-26")));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/invoices/" + inv + "/approve").with(user("inv-yonetici", "YONETICI")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
    }

    /** BR-17: e-Arşiv iptal süresi alıcıya iletildiği günden işler. */
    @Test
    void earsiv_iptal_suresi_dolunca_iptal_edilemez() throws Exception {
        long c = customer("INV-BR17", "7123450022");
        long inv = draft(c, "2094-03-01", 1, null);
        action(inv, "approve").andExpect(jsonPath("$.data.documentKind").value("E_ARCHIVE"));
        action(inv, "send").andExpect(jsonPath("$.data.status").value("SENT"));
        jdbc.update("update invoice_status_history set changed_at = changed_at - interval '9 days' where invoice_id = ?", inv);

        action(inv, "cancel").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("BR-17")));
        jdbc.update("update invoice_status_history set changed_at = changed_at + interval '2 days' where invoice_id = ?", inv);
        action(inv, "cancel").andExpect(status().isOk());
    }
}
