package com.sau.erp.invoice;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Satış faturası listesi: fatura tarihi aralığı ve cari adı/koduyla arama (günlük iyileştirme 2026-12-18).
 * Testler aynı veritabanını paylaştığı için yalnızca bu testin kullandığı 2052 yılı ve benzersiz cari kodları kullanılır.
 */
class InvoiceSearchIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor SATIS = user("srch-satis", "SATIS");
    private static final RequestPostProcessor MUHASEBE = user("srch-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor DEPO = user("srch-depo", "DEPO");

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(url).with(as)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r), "$.data.id")).longValue();
    }

    private long customer(String code, String title, String vkn) throws Exception {
        return id(post("/api/v1/parties", Map.of("code", code, "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                "title", title, "taxId", vkn, "taxOffice", "Sakarya",
                "addresses", List.of(Map.of("addressType", "BILLING", "addressLine", "Çark Caddesi 1",
                        "city", "Sakarya", "isDefault", true))), MUHASEBE).andExpect(status().isCreated()));
    }

    private long draft(long partyId, long product, long warehouse, String date) throws Exception {
        return id(post("/api/v1/invoices", Map.of("partyId", partyId, "issueDate", date, "warehouseId", warehouse,
                "lines", List.of(Map.of("productId", product, "quantity", 1))), SATIS)
                .andExpect(status().isCreated()));
    }

    @Test
    void fatura_listesi_tarih_araligi_ve_cari_adiyla_filtrelenir() throws Exception {
        String units = body(mvc.perform(get("/api/v1/definitions/units").with(DEPO)));
        long adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        String vats = body(mvc.perform(get("/api/v1/definitions/vat-rates").with(DEPO)));
        long kdv20 = ((Number) JsonPath.<List<Object>>read(vats, "$.data[?(@.name == 'KDV %20')].id").get(0)).longValue();
        long warehouse = id(post("/api/v1/warehouses", Map.of("code", "SRCH-W", "name", "Arama deposu"), DEPO));
        long product = id(post("/api/v1/products", Map.of("code", "SRCH-P", "name", "Arama ürünü",
                "productType", "GOODS", "unitId", adet, "vatRateId", kdv20, "salesPrice", 100), DEPO));

        long kirtasiye = customer("SRCH-KRT", "KIRTASİYE DÜNYASI A.Ş.", "8123456711");
        long ofis = customer("SRCH-OFS", "Ofis Market Ltd. Şti.", "9054321878");
        long ocak = draft(kirtasiye, product, warehouse, "2052-01-10");
        long subat = draft(kirtasiye, product, warehouse, "2052-02-15");
        long ofisOcak = draft(ofis, product, warehouse, "2052-01-31");

        // Tarih aralığı: iki uç dahil
        mvc.perform(get("/api/v1/invoices").param("from", "2052-01-01").param("to", "2052-01-31").with(SATIS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[*].id", containsInAnyOrder((int) ocak, (int) ofisOcak)));
        // Tek uçlu aralık (testler veritabanını paylaştığı için cari ile sınırlanır; başka testler ileri yıllar kullanır)
        mvc.perform(get("/api/v1/invoices").param("partyId", String.valueOf(kirtasiye)).param("from", "2052-02-01")
                        .with(SATIS))
                .andExpect(jsonPath("$.data.items[*].id", containsInAnyOrder((int) subat)));
        mvc.perform(get("/api/v1/invoices").param("partyId", String.valueOf(kirtasiye)).param("to", "2052-01-31")
                        .with(SATIS))
                .andExpect(jsonPath("$.data.items[*].id", containsInAnyOrder((int) ocak)));

        // Cari unvanıyla Türkçe harf duyarsız arama: "kırtasiye" büyük harfli "KIRTASİYE" unvanını bulur
        mvc.perform(get("/api/v1/invoices").param("q", "kırtasiye").param("from", "2052-01-01")
                        .param("to", "2052-12-31").with(SATIS))
                .andExpect(jsonPath("$.data.items[*].id", containsInAnyOrder((int) ocak, (int) subat)));
        // Cari koduyla arama ve tarih + cari birlikte
        mvc.perform(get("/api/v1/invoices").param("q", "srch-ofs").param("from", "2052-01-01").with(SATIS))
                .andExpect(jsonPath("$.data.items[*].id", containsInAnyOrder((int) ofisOcak)));
        mvc.perform(get("/api/v1/invoices").param("partyId", String.valueOf(kirtasiye))
                        .param("from", "2052-02-01").param("to", "2052-02-28").with(SATIS))
                .andExpect(jsonPath("$.data.totalItems").value(1));

        // Ters aralık reddedilir
        mvc.perform(get("/api/v1/invoices").param("from", "2052-02-01").param("to", "2052-01-01").with(SATIS))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("from"));
    }
}
