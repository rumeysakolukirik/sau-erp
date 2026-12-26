package com.sau.erp.stock;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Stok ve irsaliye uçtan uca: açılış, transfer, satış/alış irsaliyesi, negatif stok, iptal ve ters kayıt. */
class StockIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor DEPO = user("st-depo", "DEPO");
    private static final RequestPostProcessor SATIS = user("st-satis", "SATIS");
    private static final RequestPostProcessor MUHASEBE = user("st-muhasebe", "MUHASEBE");
    private static final AtomicInteger SEQ = new AtomicInteger();

    private long adetId;
    private long kdv20Id;

    @BeforeEach
    void definitions() throws Exception {
        String units = mvc.perform(get("/api/v1/definitions/units").with(DEPO)).andReturn().getResponse().getContentAsString();
        adetId = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        String vats = mvc.perform(get("/api/v1/definitions/vat-rates").with(DEPO)).andReturn().getResponse().getContentAsString();
        kdv20Id = ((Number) JsonPath.<List<Object>>read(vats, "$.data[?(@.name == 'KDV %20')].id").get(0)).longValue();
    }

    private ResultActions postJson(String url, Object body, RequestPostProcessor as) throws Exception {
        return mvc.perform(post(url).with(as).contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private long idOf(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id")).longValue();
    }

    private long warehouse(String code) throws Exception {
        return idOf(postJson("/api/v1/warehouses", Map.of("code", code, "name", code + " Deposu"), DEPO)
                .andExpect(status().isCreated()));
    }

    private long product(String code, String type, Integer minStock) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("code", code, "name", code + " ürünü", "productType", type,
                "unitId", adetId, "vatRateId", kdv20Id, "salesPrice", 12.5));
        if (minStock != null) body.put("minStock", minStock);
        return idOf(postJson("/api/v1/products", body, DEPO).andExpect(status().isCreated()));
    }

    private long party(String code, String role, String vkn) throws Exception {
        return idOf(postJson("/api/v1/parties", Map.of("code", code, "partyRole", role, "legalType", "CORPORATE",
                "title", code + " Ltd.", "taxId", vkn), MUHASEBE).andExpect(status().isCreated()));
    }

    private double qty(long productId, long warehouseId) throws Exception {
        String res = mvc.perform(get("/api/v1/stock/balances?productId=" + productId + "&warehouseId=" + warehouseId).with(DEPO))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> q = JsonPath.read(res, "$.data[*].quantity");
        return q.isEmpty() ? 0 : q.get(0).doubleValue();
    }

    private static Map<String, Object> despatch(String direction, String no, long partyId, long warehouseId,
                                                long productId, double quantity) {
        Map<String, Object> m = new HashMap<>();
        m.put("direction", direction);
        if (no != null) m.put("despatchNo", no);
        m.put("partyId", partyId);
        m.put("warehouseId", warehouseId);
        m.put("despatchDate", "2027-03-01");
        m.put("lines", List.of(Map.of("productId", productId, "quantity", quantity)));
        return m;
    }

    @Test
    void satis_rolu_alis_fiyatini_gormez_ikinci_rolu_olan_gorur() throws Exception {
        long id = idOf(postJson("/api/v1/products", Map.of("code", "ST-FIYAT", "name", "Fiyatlı ürün", "productType", "GOODS",
                "unitId", adetId, "vatRateId", kdv20Id, "purchasePrice", 8.25, "salesPrice", 12.5), DEPO)
                .andExpect(status().isCreated()));
        String url = "/api/v1/products/" + id;

        mvc.perform(get(url).with(SATIS)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.salesPrice").value(12.5))
                .andExpect(jsonPath("$.data.purchasePrice").doesNotExist());
        for (RequestPostProcessor as : List.of(DEPO, MUHASEBE, user("st-iki-rol", "SATIS", "MUHASEBE"))) {
            mvc.perform(get(url).with(as)).andExpect(jsonPath("$.data.purchasePrice").value(8.25));
        }
    }

    @Test
    void acilis_transfer_satis_irsaliyesi_negatif_stok_ve_iptal_akisi() throws Exception {
        int n = SEQ.incrementAndGet();
        long w1 = warehouse("ST-A" + n);
        long w2 = warehouse("ST-B" + n);
        long vida = product("ST-VIDA" + n, "GOODS", null);
        long customer = party("ST-MUS" + n, "CUSTOMER", "9876543217");

        // Açılış 100
        postJson("/api/v1/stock/movements", Map.of("productId", vida, "warehouseId", w1, "movementType", "OPENING",
                "movementDate", "2027-01-01", "quantity", 100, "description", "Açılış"), DEPO)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.quantity").value(100.0));

        // Transfer 30: A → B
        postJson("/api/v1/stock/transfers", Map.of("fromWarehouseId", w1, "toWarehouseId", w2, "movementDate", "2027-01-02",
                "lines", List.of(Map.of("productId", vida, "quantity", 30))), DEPO)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.movements[0].movementType").value("TRANSFER_OUT"))
                .andExpect(jsonPath("$.data.movements[1].movementType").value("TRANSFER_IN"));
        assertThat(qty(vida, w1)).isEqualTo(70.0);
        assertThat(qty(vida, w2)).isEqualTo(30.0);

        // Satış irsaliyesi 20 (SATIS hazırlar, DEPO onaylar)
        long d1 = idOf(postJson("/api/v1/despatches", despatch("OUT", null, customer, w1, vida, 20), SATIS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.despatchNo", startsWith("TASLAK-"))));
        assertThat(qty(vida, w1)).as("taslak stok etkilemez").isEqualTo(70.0);

        mvc.perform(post("/api/v1/despatches/" + d1 + "/approve").with(SATIS)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/despatches/" + d1 + "/approve").with(DEPO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.despatchNo", startsWith("IRS2027")));
        assertThat(qty(vida, w1)).isEqualTo(50.0);

        // 60 adet: depoda 50 var → 422
        long d2 = idOf(postJson("/api/v1/despatches", despatch("OUT", null, customer, w1, vida, 60), SATIS)
                .andExpect(status().isCreated()));
        mvc.perform(post("/api/v1/despatches/" + d2 + "/approve").with(DEPO))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", startsWith("Yetersiz stok")));
        assertThat(qty(vida, w1)).isEqualTo(50.0);

        // Onaylı irsaliyenin iptali stoğu geri getirir (ters kayıt)
        mvc.perform(post("/api/v1/despatches/" + d1 + "/cancel").with(DEPO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        assertThat(qty(vida, w1)).isEqualTo(70.0);
        mvc.perform(post("/api/v1/despatches/" + d1 + "/cancel").with(DEPO)).andExpect(status().isUnprocessableEntity());

        // Hareket geçmişi belge izini taşır
        mvc.perform(get("/api/v1/stock/movements?productId=" + vida).with(MUHASEBE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[*].movementType", hasItem("REVERSAL")))
                .andExpect(jsonPath("$.data.items[*].movementType", hasItem("SALE")))
                .andExpect(jsonPath("$.data.totalItems").value(5)); // açılış, transfer çıkış/giriş, satış, ters kayıt
    }

    @Test
    void alis_irsaliyesi_stok_artirir_hizmet_stok_hareketi_uretmez_ve_yetkiler() throws Exception {
        int n = SEQ.incrementAndGet();
        long w = warehouse("ST-C" + n);
        long somun = product("ST-SOMUN" + n, "GOODS", 1000);
        long nakliye = product("ST-NAKLIYE" + n, "SERVICE", null);
        long supplier = party("ST-TED" + n, "SUPPLIER", "4567890128");

        // SATIS alış irsaliyesi giremez; tedarikçi no zorunlu
        postJson("/api/v1/despatches", despatch("IN", "A-1", supplier, w, somun, 10), SATIS)
                .andExpect(status().isForbidden());
        postJson("/api/v1/despatches", despatch("IN", null, supplier, w, somun, 10), DEPO)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("despatchNo"));

        Map<String, Object> body = despatch("IN", "A-1", supplier, w, somun, 10);
        body.put("lines", List.of(Map.of("productId", somun, "quantity", 10), Map.of("productId", nakliye, "quantity", 1)));
        long d = idOf(postJson("/api/v1/despatches", body, DEPO).andExpect(status().isCreated()));
        mvc.perform(post("/api/v1/despatches/" + d + "/approve").with(DEPO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.despatchNo").value("A-1"))
                .andExpect(jsonPath("$.data.lines[1].movesStock").value(false));
        assertThat(qty(somun, w)).isEqualTo(10.0);

        // Aynı tedarikçiden aynı numara tekrar girilemez
        postJson("/api/v1/despatches", despatch("IN", "A-1", supplier, w, somun, 1), DEPO)
                .andExpect(status().isConflict());

        // Tedarikçiye (müşteri olmayan cariye) satış irsaliyesi kesilemez
        postJson("/api/v1/despatches", despatch("OUT", null, supplier, w, somun, 1), DEPO)
                .andExpect(status().isUnprocessableEntity());

        // Hizmete elle stok hareketi girilemez
        postJson("/api/v1/stock/movements", Map.of("productId", nakliye, "warehouseId", w, "movementType", "OPENING",
                "movementDate", "2027-01-01", "quantity", 5, "description", "x"), DEPO)
                .andExpect(status().isUnprocessableEntity());

        // Minimum stok (1000) altında
        mvc.perform(get("/api/v1/stock/below-minimum").with(SATIS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].productId", hasItem((int) somun)));

        // Ürün detayı depo bazında stok
        mvc.perform(get("/api/v1/products/" + somun).with(SATIS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalQuantity").value(10.0))
                .andExpect(jsonPath("$.data.belowMinimum").value(true))
                .andExpect(jsonPath("$.data.unitCode").value("ADET"));

        // Faturada ürün seçilince KDV oranı listeden gelir
        mvc.perform(get("/api/v1/products?q=ST-").with(SATIS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].vatRate").isNumber());

        // Ürün kartını SATIS açamaz; hizmet stok takip edilmez
        postJson("/api/v1/products", Map.of("code", "ST-X" + n, "name", "x", "productType", "GOODS",
                "unitId", adetId, "vatRateId", kdv20Id), SATIS)
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/products/" + nakliye).with(DEPO))
                .andExpect(jsonPath("$.data.trackStock").value(false));
    }

    @Test
    void ayni_depoya_transfer_ve_sifir_miktar_reddedilir() throws Exception {
        int n = SEQ.incrementAndGet();
        long w = warehouse("ST-D" + n);
        long p = product("ST-PUL" + n, "GOODS", null);

        postJson("/api/v1/stock/transfers", Map.of("fromWarehouseId", w, "toWarehouseId", w, "movementDate", "2027-01-02",
                "lines", List.of(Map.of("productId", p, "quantity", 1))), DEPO)
                .andExpect(status().isBadRequest());
        postJson("/api/v1/stock/movements", Map.of("productId", p, "warehouseId", w, "movementType", "COUNT_ADJ",
                "movementDate", "2027-01-01", "quantity", 0, "description", "x"), DEPO)
                .andExpect(status().isBadRequest());
        postJson("/api/v1/stock/movements", Map.of("productId", p, "warehouseId", w, "movementType", "COUNT_ADJ",
                "movementDate", "2027-01-01", "quantity", -1, "description", "Sayım eksiği"), DEPO)
                .andExpect(status().isUnprocessableEntity());
    }
}
