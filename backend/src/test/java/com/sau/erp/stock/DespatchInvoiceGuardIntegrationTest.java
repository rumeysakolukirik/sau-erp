package com.sau.erp.stock;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Hata avı 2026-12-21 (stok ve irsaliye): irsaliye iptali ile irsaliyeden fatura arasındaki tutarlılık.
 * Faturanın irsaliyeli satırları stok hareketi üretmez; bu yüzden irsaliye ile fatura birbirinden
 * habersiz iptal edilir/onaylanırsa stok yanlış kalır. Fatura serileri yıl bazında olduğu için 2063 kullanılır.
 */
class DespatchInvoiceGuardIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor SATIS = user("dig-satis", "SATIS");
    private static final RequestPostProcessor MUHASEBE = user("dig-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor DEPO = user("dig-depo", "DEPO");
    private static final AtomicInteger SEQ = new AtomicInteger();

    private long warehouse;
    private long product;
    private long customer;

    @BeforeEach
    void setUp() throws Exception {
        int n = SEQ.incrementAndGet();
        String units = body(mvc.perform(get("/api/v1/definitions/units").with(DEPO)));
        long adetId = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        String vats = body(mvc.perform(get("/api/v1/definitions/vat-rates").with(DEPO)));
        long kdv20Id = ((Number) JsonPath.<List<Object>>read(vats, "$.data[?(@.name == 'KDV %20')].id").get(0)).longValue();
        warehouse = id(post("/api/v1/warehouses", Map.of("code", "DIG-W" + n, "name", "İrsaliye-fatura deposu " + n), DEPO));
        product = id(post("/api/v1/products", Map.of("code", "DIG-P" + n, "name", "İrsaliye-fatura ürünü " + n,
                "productType", "GOODS", "unitId", adetId, "vatRateId", kdv20Id, "salesPrice", 100), DEPO));
        post("/api/v1/stock/movements", Map.of("productId", product, "warehouseId", warehouse, "movementType", "OPENING",
                "movementDate", "2063-01-01", "quantity", 50, "description", "Açılış"), DEPO)
                .andExpect(status().isCreated());
        String vkn = n == 1 ? "8811223348" : "8811223356";
        customer = id(post("/api/v1/parties", Map.of("code", "DIG-C" + n, "partyRole", "CUSTOMER",
                "legalType", "CORPORATE", "title", "DIG Müşteri " + n + " A.Ş.", "taxId", vkn, "taxOffice", "Sakarya",
                "addresses", List.of(Map.of("addressType", "BILLING", "addressLine", "Çark Caddesi 1",
                        "city", "Sakarya", "isDefault", true))), MUHASEBE).andExpect(status().isCreated()));
    }

    // ------------------------------------------------------------------ yardımcılar

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(url).with(as)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private ResultActions action(String url, RequestPostProcessor as) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(url).with(as));
    }

    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r), "$.data.id")).longValue();
    }

    private double stock() throws Exception {
        String res = body(mvc.perform(get("/api/v1/stock/balances?productId=" + product + "&warehouseId=" + warehouse).with(DEPO)));
        List<Number> q = JsonPath.read(res, "$.data[*].quantity");
        return q.isEmpty() ? 0 : q.get(0).doubleValue();
    }

    /** 10 adetlik onaylı satış irsaliyesi (stok 50 → 40). */
    private long approvedDespatch() throws Exception {
        long d = id(post("/api/v1/despatches", Map.of("direction", "OUT", "partyId", customer, "warehouseId", warehouse,
                "despatchDate", "2063-03-01", "lines", List.of(Map.of("productId", product, "quantity", 10))), SATIS)
                .andExpect(status().isCreated()));
        action("/api/v1/despatches/" + d + "/approve", DEPO).andExpect(status().isOk());
        assertThat(stock()).isEqualTo(40.0);
        return d;
    }

    private long invoiceFromDespatch(long despatch) throws Exception {
        return id(post("/api/v1/invoices/from-despatches", Map.of("despatchIds", List.of(despatch),
                "issueDate", "2063-03-02"), SATIS).andExpect(status().isCreated()));
    }

    // ------------------------------------------------------------------ testler

    @Test
    void kismen_faturalanmis_irsaliye_iptal_edilemez() throws Exception {
        long despatch = approvedDespatch();
        long inv = invoiceFromDespatch(despatch);

        // Faturada yalnızca 4 adet kalsın (kısmi faturalama)
        String draft = body(mvc.perform(get("/api/v1/invoices/" + inv).with(SATIS)));
        Map<String, Object> partial = new HashMap<>();
        partial.put("partyId", customer);
        partial.put("issueDate", "2063-03-02");
        partial.put("version", JsonPath.read(draft, "$.data.version"));
        partial.put("lines", List.of(Map.of("productId", product, "quantity", 4,
                "despatchLineId", JsonPath.read(draft, "$.data.lines[0].despatchLineId"))));
        mvc.perform(MockMvcRequestBuilders.put("/api/v1/invoices/" + inv).with(SATIS)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(partial)))
                .andExpect(status().isOk());
        action("/api/v1/invoices/" + inv + "/approve", MUHASEBE).andExpect(status().isOk());
        mvc.perform(get("/api/v1/despatches/" + despatch).with(DEPO))
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.lines[0].invoicedQuantity").value(4.0));

        // Önceden iptal kabul ediliyor, 10 adet stoğa dönüyordu (stok 50): faturalanan 4 adet "yeniden" satılabilir hale geliyordu
        action("/api/v1/despatches/" + despatch + "/cancel", DEPO)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("faturalanmış")));
        assertThat(stock()).isEqualTo(40.0);

        // Fatura iptal edilince irsaliye iptal edilebilir; stok açılış durumuna döner
        action("/api/v1/invoices/" + inv + "/cancel", MUHASEBE).andExpect(status().isOk());
        action("/api/v1/despatches/" + despatch + "/cancel", DEPO)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        assertThat(stock()).isEqualTo(50.0);
    }

    @Test
    void iptal_edilmis_irsaliyeden_hazirlanan_taslak_fatura_onaylanamaz() throws Exception {
        long despatch = approvedDespatch();
        long inv = invoiceFromDespatch(despatch);

        // Taslak fatura beklerken depo irsaliyeyi iptal ediyor: stok 50'ye döner
        action("/api/v1/despatches/" + despatch + "/cancel", DEPO).andExpect(status().isOk());
        assertThat(stock()).isEqualTo(50.0);

        // Önceden fatura onaylanıyordu; irsaliyeli satır stok düşmediği için 10 adet satılmış ama stokta görünüyordu
        action("/api/v1/invoices/" + inv + "/approve", MUHASEBE)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("CANCELLED")));
        mvc.perform(get("/api/v1/invoices/" + inv).with(SATIS)).andExpect(jsonPath("$.data.status").value("DRAFT"));
        mvc.perform(get("/api/v1/despatches/" + despatch).with(DEPO))
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.lines[0].invoicedQuantity").value(0.0));
        assertThat(stock()).isEqualTo(50.0);
    }
}
