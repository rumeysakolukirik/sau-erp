package com.sau.erp.invoice;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Daha önce testi olmayan fatura kuralları (BR-02, BR-03, BR-05, BR-08, BR-15) ve dövizli fiyat. Fatura yılları 2111-2115, 2118-2120. */
class InvoiceRuleIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor SATIS = user("rule-satis", "SATIS");
    private static final RequestPostProcessor MUHASEBE = user("rule-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor DEPO = user("rule-depo", "DEPO");
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    private JdbcTemplate jdbc;

    private long warehouse;
    private long product;

    @BeforeEach
    void setUp() throws Exception {
        int n = SEQ.incrementAndGet();
        long unit = idByField("/api/v1/definitions/units", "code", "ADET");
        long vat = idByField("/api/v1/definitions/vat-rates", "name", "KDV %20");
        warehouse = id(send(post("/api/v1/warehouses"), Map.of("code", "RULE-W" + n, "name", "Kural deposu " + n), DEPO));
        product = id(send(post("/api/v1/products"), Map.of("code", "RULE-P" + n, "name", "Kural ürünü " + n,
                "productType", "GOODS", "unitId", unit, "vatRateId", vat, "salesPrice", 100), DEPO));
        send(post("/api/v1/stock/movements"), Map.of("productId", product, "warehouseId", warehouse,
                "movementType", "OPENING", "movementDate", "2027-01-01", "quantity", 50, "description", "Açılış"), DEPO)
                .andExpect(status().isCreated());
    }

    // ------------------------------------------------------------------ yardımcılar

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions send(MockHttpServletRequestBuilder request, Object body, RequestPostProcessor as) throws Exception {
        return mvc.perform(request.with(as).contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private static long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r.andExpect(status().isCreated())), "$.data.id")).longValue();
    }

    private long idByField(String url, String field, String value) throws Exception {
        List<Number> ids = JsonPath.read(body(mvc.perform(get(url).with(DEPO))),
                "$.data[?(@." + field + " == '" + value + "')].id");
        return ids.get(0).longValue();
    }

    private long customer(String code, String vkn) throws Exception {
        return customer(code, vkn, "TRY");
    }

    private long customer(String code, String vkn, String currency) throws Exception {
        return id(send(post("/api/v1/parties"), Map.of("code", code, "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                "title", code + " A.Ş.", "taxId", vkn, "taxOffice", "Sakarya", "currencyCode", currency,
                "addresses", List.of(Map.of("addressType", "BILLING", "addressLine", "Çark Caddesi 1",
                        "city", "Sakarya", "isDefault", true))), MUHASEBE));
    }

    private Map<String, Object> invoice(long partyId, String date) {
        Map<String, Object> body = new HashMap<>();
        body.put("partyId", partyId);
        body.put("issueDate", date);
        body.put("warehouseId", warehouse);
        body.put("lines", List.of(Map.of("productId", product, "quantity", 1)));
        return body;
    }

    private long draft(long partyId, String date) throws Exception {
        return id(send(post("/api/v1/invoices"), invoice(partyId, date), SATIS));
    }

    private ResultActions approve(long invoiceId) throws Exception {
        return mvc.perform(post("/api/v1/invoices/" + invoiceId + "/approve").with(MUHASEBE));
    }

    private long sequenceOf(long invoiceId) throws Exception {
        String no = JsonPath.read(body(approve(invoiceId).andExpect(status().isOk())), "$.data.invoiceNo");
        assertThat(no).hasSize(16);
        return Long.parseLong(no.substring(7));
    }

    // ------------------------------------------------------------------ testler

    @Test
    void onayli_fatura_duzenlenemez_ve_silinemez() throws Exception {
        long c = customer("RULE-BR02", "8460122712");
        long inv = draft(c, "2111-03-01");
        approve(inv).andExpect(status().isOk());
        int version = JsonPath.read(body(mvc.perform(get("/api/v1/invoices/" + inv).with(SATIS))), "$.data.version");

        Map<String, Object> changed = invoice(c, "2111-03-02");
        changed.put("version", version);
        send(put("/api/v1/invoices/" + inv), changed, SATIS)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("BR-02")));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/v1/invoices/" + inv).with(SATIS))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/v1/invoices/" + inv).with(SATIS))
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.issueDate").value("2111-03-01"));
    }

    /** Onay hata alırsa sıra numarası harcanmaz; sonraki fatura bir sonraki numarayı alır. */
    @Test
    void fatura_numaralari_seri_icinde_bosluksuz_ilerler() throws Exception {
        long c = customer("RULE-BR03", "8460122720");
        long first = sequenceOf(draft(c, "2112-03-10"));
        approve(draft(c, "2112-03-01")).andExpect(status().isUnprocessableEntity());
        assertThat(sequenceOf(draft(c, "2112-03-10"))).isEqualTo(first + 1);
    }

    @Test
    void irsaliyeden_yedi_gunden_sonra_kesilen_faturaya_uyari_dusulur() throws Exception {
        long c = customer("RULE-BR05", "8460122738");
        assertThat(historyNotes(invoicedAfter(c, "2113-03-01", "2113-03-08"))).noneMatch(n -> n.contains("BR-05"));
        assertThat(historyNotes(invoicedAfter(c, "2113-03-02", "2113-03-10"))).anyMatch(n -> n.contains("BR-05"));
    }

    private long invoicedAfter(long partyId, String despatchDate, String invoiceDate) throws Exception {
        long despatch = id(send(post("/api/v1/despatches"), Map.of("direction", "OUT", "partyId", partyId,
                "warehouseId", warehouse, "despatchDate", despatchDate,
                "lines", List.of(Map.of("productId", product, "quantity", 1))), DEPO));
        mvc.perform(post("/api/v1/despatches/" + despatch + "/approve").with(DEPO)).andExpect(status().isOk());
        long inv = id(send(post("/api/v1/invoices/from-despatches"),
                Map.of("despatchIds", List.of(despatch), "issueDate", invoiceDate), SATIS));
        approve(inv).andExpect(status().isOk());
        return inv;
    }

    private List<String> historyNotes(long invoiceId) throws Exception {
        return JsonPath.read(body(mvc.perform(get("/api/v1/invoices/" + invoiceId).with(SATIS))),
                "$.data.history[?(@.note)].note");
    }

    @Test
    void dovizli_faturada_kur_zorunludur_cariye_tl_karsiligi_yazilir() throws Exception {
        long c = customer("RULE-BR08", "8460122745");
        Map<String, Object> usd = invoice(c, "2114-03-01");
        usd.put("currencyCode", "USD");
        // Fiyat USD olarak yazılır; boş bırakılsaydı karttaki 100 TL kurla çevrilirdi
        usd.put("lines", List.of(Map.of("productId", product, "quantity", 1, "unitPrice", 100)));
        send(post("/api/v1/invoices"), usd, SATIS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[*].field", hasItem("exchangeRate")));

        usd.put("exchangeRate", 30);
        approve(id(send(post("/api/v1/invoices"), usd, SATIS)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.payableAmount").value(120.0));
        mvc.perform(get("/api/v1/parties/" + c).with(MUHASEBE))
                .andExpect(jsonPath("$.data.balance.balance").value(3600.0));
    }

    private long despatchOf(long partyId, String date) throws Exception {
        long despatch = id(send(post("/api/v1/despatches"), Map.of("direction", "OUT", "partyId", partyId,
                "warehouseId", warehouse, "despatchDate", date,
                "lines", List.of(Map.of("productId", product, "quantity", 1))), DEPO));
        mvc.perform(post("/api/v1/despatches/" + despatch + "/approve").with(DEPO)).andExpect(status().isOk());
        return despatch;
    }

    private void usdRate(String date, String rate) {
        jdbc.update("insert into exchange_rate (currency_code, rate_date, buying_rate, selling_rate) "
                + "values ('USD', ?::date, ?::numeric, ?::numeric)", date, rate, rate);
    }

    /** Hata avı 2027-01-02: istekte kur alanı olmadığı için dövizli carinin irsaliyesi hiç faturalanamıyordu. */
    @Test
    void dovizli_carinin_irsaliyesi_onerilen_veya_yazilan_kurla_faturalanir() throws Exception {
        long c = customer("RULE-USD1", "8460123006", "USD");
        long despatch = despatchOf(c, "2118-03-02");
        send(post("/api/v1/invoices/from-despatches"), Map.of("despatchIds", List.of(despatch), "issueDate", "2118-03-03"), SATIS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[*].field", hasItem("exchangeRate")));

        // Karttaki 100 TL, 1 USD = 40 TL kurundan 2,5 USD olur
        send(post("/api/v1/invoices/from-despatches"), Map.of("despatchIds", List.of(despatch), "issueDate", "2118-03-03",
                "exchangeRate", 40), SATIS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.currencyCode").value("USD"))
                .andExpect(jsonPath("$.data.lines[0].unitPrice").value(2.5));

        usdRate("2118-03-02", "50");
        send(post("/api/v1/invoices/from-despatches"), Map.of("despatchIds", List.of(despatch), "issueDate", "2118-03-03"), SATIS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.exchangeRate").value(50.0))
                .andExpect(jsonPath("$.data.lines[0].unitPrice").value(2.0));
    }

    /** Hata avı 2027-01-02: kartta 100 USD olan ürün, TL faturaya 100 TL olarak yazılıyordu. */
    @Test
    void karttaki_doviz_fiyati_fatura_para_birimine_cevrilir() throws Exception {
        long c = customer("RULE-USD2", "8460123014");
        jdbc.update("update product set currency_code = 'USD' where id = ?", product);
        send(post("/api/v1/invoices"), invoice(c, "2119-03-03"), SATIS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[*].field", hasItem("lines[0].unitPrice")))
                .andExpect(jsonPath("$.error.details[0].message", containsString("USD")));

        usdRate("2119-03-02", "42.5");
        send(post("/api/v1/invoices"), invoice(c, "2119-03-03"), SATIS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.currencyCode").value("TRY"))
                .andExpect(jsonPath("$.data.lines[0].unitPrice").value(4250.0));
    }

    /** Hata avı 2027-01-02: %33,333 iskonto 33,33 olarak saklanıyor ama tutar 33,333 ile hesaplanıyordu. */
    @Test
    void iki_haneden_uzun_oran_kabul_edilmez() throws Exception {
        long c = customer("RULE-HANE", "8460123022");
        Map<String, Object> body = invoice(c, "2120-03-01");
        body.put("lines", List.of(Map.of("productId", product, "quantity", 1, "discountRate", 33.333)));
        send(post("/api/v1/invoices"), body, SATIS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[*].field", hasItem("lines[0].discountRate")));
        body.put("lines", List.of(Map.of("productId", product, "quantity", 1, "discountRate", 33.33)));
        send(post("/api/v1/invoices"), body, SATIS).andExpect(status().isCreated());
    }

    @Test
    void pasif_urun_veya_cariyle_fatura_kesilemez() throws Exception {
        long c = customer("RULE-BR15", "8460122753");
        long inv = draft(c, "2115-03-01");
        mvc.perform(post("/api/v1/products/" + product + "/deactivate").with(DEPO)).andExpect(status().isOk());
        send(post("/api/v1/invoices"), invoice(c, "2115-03-01"), SATIS)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("BR-15")));

        // Taslaktan sonra pasife alınan cariye onay da verilmez
        mvc.perform(post("/api/v1/parties/" + c + "/deactivate").with(MUHASEBE)).andExpect(status().isOk());
        approve(inv).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("BR-15")));
    }
}
