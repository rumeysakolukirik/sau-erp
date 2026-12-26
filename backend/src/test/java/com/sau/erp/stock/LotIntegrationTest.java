package com.sau.erp.stock;

import com.fasterxml.jackson.databind.JsonNode;
import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Şube, bölge, parti ve SKT kuralları (SUB-01, SKT-01..04, BR-29, BR-30). */
class LotIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor DEPO = user("lot-depo", "DEPO");
    private static final RequestPostProcessor YONETICI = user("lot-yonetici", "YONETICI");
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Istanbul"));
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    private JdbcTemplate jdbc;

    private int unitId;
    private int vatId;
    private long partyId;
    private long warehouse;
    private String code;

    @BeforeEach
    void setUp() throws Exception {
        code = "LT" + SEQ.incrementAndGet();
        unitId = jdbc.queryForObject("select id from unit where code = 'ADET'", Integer.class);
        vatId = jdbc.queryForObject("select id from vat_rate where rate = 10", Integer.class);
        warehouse = id(call(post("/api/v1/warehouses"), DEPO, Map.of("code", code + "-M", "name", "Merkez")));
        List<Long> parties = jdbc.queryForList("select id from party where code = 'LOT-CARI'", Long.class);
        partyId = parties.isEmpty() ? jdbc.queryForObject("insert into party (code, legal_type, party_role, title, tax_id, "
                + "tax_office) values ('LOT-CARI','CORPORATE','BOTH','Lot Bayi','7320000038','Sakarya') returning id", Long.class)
                : parties.get(0);
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder r,
                               RequestPostProcessor who, Object body) throws Exception {
        return mvc.perform(r.with(who).contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private long id(ResultActions r) throws Exception {
        String body = r.andReturn().getResponse().getContentAsString();
        assertThat(r.andReturn().getResponse().getStatus()).as(body).isLessThan(300);
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }

    private Map<String, Object> productBody(String productCode, String kind) {
        Map<String, Object> m = new HashMap<>(Map.of("code", productCode, "name", "Yoğurt " + productCode,
                "productType", "GOODS", "unitId", unitId, "vatRateId", vatId));
        m.put("expiryKind", kind);
        return m;
    }

    private long product(String suffix, String kind) throws Exception {
        return id(call(post("/api/v1/products"), DEPO, productBody(code + suffix, kind)));
    }

    private ResultActions opening(long product, long warehouseId, String lot, LocalDate expiry, int quantity) throws Exception {
        Map<String, Object> m = new HashMap<>(Map.of("productId", product, "warehouseId", warehouseId,
                "movementType", "OPENING", "movementDate", TODAY.toString(), "quantity", quantity, "unitCost", 150,
                "description", "açılış"));
        m.put("lotNo", lot);
        m.put("expiryDate", expiry == null ? null : expiry.toString());
        return call(post("/api/v1/stock/movements"), DEPO, m);
    }

    private long despatch(String direction, long warehouseId, Map<String, Object> line) throws Exception {
        Map<String, Object> m = new HashMap<>(Map.of("direction", direction, "partyId", partyId, "warehouseId", warehouseId,
                "despatchDate", TODAY.toString(), "lines", List.of(line)));
        if (direction.equals("IN")) {
            m.put("despatchNo", code + "-" + SEQ.incrementAndGet());
        }
        return id(call(post("/api/v1/despatches"), DEPO, m));
    }

    private ResultActions approve(long despatchId) throws Exception {
        return mvc.perform(post("/api/v1/despatches/" + despatchId + "/approve").with(DEPO));
    }

    private Map<String, BigDecimal> lots(long product) {
        Map<String, BigDecimal> m = new HashMap<>();
        jdbc.query("select l.lot_no, sum(x.quantity) q from stock_movement x join stock_lot l on l.id = x.lot_id "
                + "where x.product_id = ? group by l.lot_no", rs -> {
            m.put(rs.getString(1), rs.getBigDecimal(2).stripTrailingZeros());
        }, product);
        return m;
    }

    private long lotId(long product, String lotNo) {
        return jdbc.queryForObject("select id from stock_lot where product_id = ? and lot_no = ?", Long.class, product, lotNo);
    }

    @Test
    void partisiz_hareket_kaydedilemez_takipsiz_urun_eskisi_gibi_calisir() throws Exception {
        long yogurt = product("Y", "STT");
        opening(yogurt, warehouse, null, null, 10).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message", containsString("BR-30")));
        long kalem = product("K", null);
        opening(kalem, warehouse, null, null, 10).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select count(*) from stock_movement where product_id = ? and lot_id is null",
                Integer.class, kalem)).isEqualTo(1);
        // Alış irsaliyesinde de parti zorunlu; tarihi geçmiş mal kabul edilmez
        approve(despatch("IN", warehouse, Map.of("productId", yogurt, "quantity", 5))).andExpect(status().isBadRequest());
        approve(despatch("IN", warehouse, Map.of("productId", yogurt, "quantity", 5, "lotNo", "ESKI",
                "expiryDate", TODAY.minusDays(1).toString()))).andExpect(status().isBadRequest());
        approve(despatch("IN", warehouse, Map.of("productId", yogurt, "quantity", 5, "lotNo", "P1",
                "expiryDate", TODAY.plusDays(9).toString()))).andExpect(status().isOk());
        assertThat(lots(yogurt)).containsEntry("P1", new BigDecimal("5"));
    }

    @Test
    void ayni_partinin_iki_tarihi_olamaz_ve_stoktayken_takip_degismez() throws Exception {
        long yogurt = product("Y", "STT");
        opening(yogurt, warehouse, "P1", TODAY.plusDays(9), 10).andExpect(status().isCreated());
        opening(yogurt, warehouse, "P1", TODAY.plusDays(8), 10).andExpect(status().isBadRequest());
        Map<String, Object> body = productBody(code + "Y", null);
        body.put("version", 0);
        call(put("/api/v1/products/" + yogurt), DEPO, body).andExpect(status().isBadRequest());
    }

    @Test
    void cikista_tarihi_en_yakin_parti_once_gider_baska_parti_gerekce_ister() throws Exception {
        long yogurt = product("Y", "STT");
        opening(yogurt, warehouse, "UZAK", TODAY.plusDays(20), 10);
        opening(yogurt, warehouse, "YAKIN", TODAY.plusDays(5), 4);

        approve(despatch("OUT", warehouse, Map.of("productId", yogurt, "quantity", 6))).andExpect(status().isOk());
        assertThat(lots(yogurt).get("YAKIN")).isEqualByComparingTo("0");
        assertThat(lots(yogurt).get("UZAK")).isEqualByComparingTo("8");

        opening(yogurt, warehouse, "YAKIN2", TODAY.plusDays(5), 4);
        long uzak = lotId(yogurt, "UZAK");
        approve(despatch("OUT", warehouse, Map.of("productId", yogurt, "quantity", 1, "lotId", uzak)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message", containsString("YAKIN2")));
        long withReason = despatch("OUT", warehouse, Map.of("productId", yogurt, "quantity", 1, "lotId", uzak,
                "lotReason", "Müşteri uzun tarihli istedi"));
        approve(withReason).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select lot_reason from stock_movement where lot_reason is not null and product_id = ?",
                String.class, yogurt)).isEqualTo("Müşteri uzun tarihli istedi");
        // İptal, malı çıktığı partiye geri koyar
        mvc.perform(post("/api/v1/despatches/" + withReason + "/cancel").with(DEPO)).andExpect(status().isOk());
        assertThat(lots(yogurt).get("UZAK")).isEqualByComparingTo("8");
    }

    @Test
    void stt_gecen_satilamaz_tett_gecen_yonetici_karariyla_satilir() throws Exception {
        long sut = product("S", "STT");
        opening(sut, warehouse, "S1", TODAY.minusDays(1), 10);
        approve(despatch("OUT", warehouse, Map.of("productId", sut, "quantity", 1))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("S1 partisinin son tüketim tarihi")));
        call(post("/api/v1/stock/lots/" + lotId(sut, "S1") + "/allow-sale"), YONETICI, Map.of("note", "x"))
                .andExpect(status().isUnprocessableEntity());

        long makarna = product("T", "TETT");
        opening(makarna, warehouse, "T1", TODAY.minusDays(1), 10);
        long out = despatch("OUT", warehouse, Map.of("productId", makarna, "quantity", 1));
        approve(out).andExpect(status().isUnprocessableEntity());
        String allow = "/api/v1/stock/lots/" + lotId(makarna, "T1") + "/allow-sale";
        call(post(allow), DEPO, Map.of("note", "x")).andExpect(status().isForbidden());
        call(post(allow), YONETICI, Map.of("note", "Ambalaj sağlam")).andExpect(status().isOk());
        approve(out).andExpect(status().isOk());
        mvc.perform(get("/api/v1/stock/lots").param("productId", "" + makarna).with(DEPO))
                .andExpect(jsonPath("$.data[0].status").value("ALLOWED")).andExpect(jsonPath("$.data[0].quantity").value(9));
    }

    @Test
    void imha_fire_hareketi_olur() throws Exception {
        long sut = product("S", "STT");
        opening(sut, warehouse, "S1", TODAY.minusDays(1), 10);
        long lot = lotId(sut, "S1");
        call(post("/api/v1/stock/lots/waste"), DEPO, Map.of("lotId", lot, "warehouseId", warehouse, "quantity", 11,
                "description", "tarihi geçti")).andExpect(status().isBadRequest());
        call(post("/api/v1/stock/lots/waste"), DEPO, Map.of("lotId", lot, "warehouseId", warehouse, "quantity", 10,
                "description", "tarihi geçti")).andExpect(status().isOk());
        Map<String, Object> m = jdbc.queryForMap("select quantity, unit_cost from stock_movement where product_id = ? "
                + "and movement_type = 'WASTE'", sut);
        assertThat((BigDecimal) m.get("quantity")).isEqualByComparingTo("-10");
        assertThat((BigDecimal) m.get("unit_cost")).isEqualByComparingTo("150");
        mvc.perform(get("/api/v1/stock/lots").param("productId", "" + sut).with(DEPO))
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void ayni_partiyi_ayni_anda_cikaranlar_stogu_eksiye_dusuremez() throws Exception {
        long yogurt = product("Y", "STT");
        opening(yogurt, warehouse, "P1", TODAY.plusDays(9), 10);
        int users = 8;
        List<Long> despatches = new ArrayList<>();
        for (int i = 0; i < users; i++) {
            despatches.add(despatch("OUT", warehouse, Map.of("productId", yogurt, "quantity", 3)));
        }
        CyclicBarrier start = new CyclicBarrier(users);
        int approved = 0;
        try (var pool = Executors.newFixedThreadPool(users)) {
            List<Future<Integer>> results = despatches.stream().map(d -> pool.submit(() -> {
                start.await();
                return approve(d).andReturn().getResponse().getStatus();
            })).toList();
            for (Future<Integer> r : results) {
                approved += r.get() == 200 ? 1 : 0;
            }
        }
        assertThat(approved).isEqualTo(3); // 10 adetten 3'erli en çok üç çıkış
        assertThat(lots(yogurt).get("P1")).isEqualByComparingTo("1");
    }

    @Test
    void bolge_muduru_yalnizca_kendi_bolgesini_sube_calisani_yalnizca_kendi_subesini_gorur() throws Exception {
        long bolge1 = id(call(post("/api/v1/regions"), YONETICI, Map.of("code", code + "-B1", "name", "Bölge 1")));
        long bolge2 = id(call(post("/api/v1/regions"), YONETICI, Map.of("code", code + "-B2", "name", "Bölge 2")));
        call(post("/api/v1/warehouses"), DEPO, Map.of("code", code + "-X", "name", "Bölgesiz", "kind", "BRANCH"))
                .andExpect(status().isBadRequest());
        long s1 = id(call(post("/api/v1/warehouses"), DEPO, Map.of("code", code + "-S1", "name", "Şube 1", "kind", "BRANCH",
                "regionId", bolge1)));
        long s2 = id(call(post("/api/v1/warehouses"), DEPO, Map.of("code", code + "-S2", "name", "Şube 2", "kind", "BRANCH",
                "regionId", bolge2)));
        long yogurt = product("Y", "STT");
        opening(yogurt, s1, "P1", TODAY.plusDays(9), 10);
        opening(yogurt, s2, "P1", TODAY.plusDays(9), 20);

        RequestPostProcessor mudur = user("lot-mudur-" + code, "BOLGE_MUDURU");
        mvc.perform(get("/api/v1/stock/balances").with(mudur)).andExpect(jsonPath("$.data.length()").value(0));
        assign(mudur, Map.of("regionId", bolge1));
        mvc.perform(get("/api/v1/stock/balances").with(mudur)).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].quantity").value(10));
        mvc.perform(get("/api/v1/warehouses").with(mudur)).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].regionName").value("Bölge 1"));
        mvc.perform(get("/api/v1/products/" + yogurt).with(mudur)).andExpect(jsonPath("$.data.totalQuantity").value(10));
        mvc.perform(get("/api/v1/stock/lots").with(mudur)).andExpect(jsonPath("$.data.length()").value(1));
        mvc.perform(get("/api/v1/stock/movements").param("warehouseId", "" + s2).with(mudur)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/stock/movements").param("productId", "" + yogurt).with(mudur))
                .andExpect(jsonPath("$.data.totalItems").value(1));
        mvc.perform(get("/api/v1/parties").with(mudur)).andExpect(status().isForbidden());

        RequestPostProcessor sube = user("lot-sube-" + code, "DEPO");
        assign(sube, Map.of("warehouseId", s2));
        mvc.perform(get("/api/v1/stock/balances").with(sube)).andExpect(jsonPath("$.data[0].quantity").value(20))
                .andExpect(jsonPath("$.data.length()").value(1));
        call(post("/api/v1/stock/lots/waste"), sube, Map.of("lotId", lotId(yogurt, "P1"), "warehouseId", s1, "quantity", 1,
                "description", "x")).andExpect(status().isForbidden());
        call(post("/api/v1/warehouses"), sube, Map.of("code", code + "-Z", "name", "Z")).andExpect(status().isForbidden());
        // Şubeden çıkış onaysız yapılamaz
        call(post("/api/v1/stock/transfers"), DEPO, Map.of("fromWarehouseId", s1, "toWarehouseId", s2, "movementDate",
                TODAY.toString(), "lines", List.of(Map.of("productId", yogurt, "quantity", 1))))
                .andExpect(status().isUnprocessableEntity());
    }

    private void assign(RequestPostProcessor who, Map<String, Object> scope) throws Exception {
        long userId = id(mvc.perform(get("/api/v1/me").with(who)));
        call(put("/api/v1/regions/users/" + userId), YONETICI, scope).andExpect(status().isOk());
    }

    @Test
    void merkezden_transfer_partiyi_tasir() throws Exception {
        long yogurt = product("Y", "STT");
        long other = id(call(post("/api/v1/warehouses"), DEPO, Map.of("code", code + "-N", "name", "İkinci depo")));
        opening(yogurt, warehouse, "P1", TODAY.plusDays(5), 10);
        opening(yogurt, warehouse, "P2", TODAY.plusDays(15), 10);
        call(post("/api/v1/stock/transfers"), DEPO, Map.of("fromWarehouseId", warehouse, "toWarehouseId", other,
                "movementDate", TODAY.toString(), "lines", List.of(Map.of("productId", yogurt, "quantity", 12))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.movements.length()").value(4));
        String body = mvc.perform(get("/api/v1/stock/lots").param("productId", "" + yogurt).param("warehouseId", "" + other)
                .with(DEPO)).andReturn().getResponse().getContentAsString();
        JsonNode rows = json.readTree(body).get("data");
        assertThat(rows.get(0).get("lotNo").asText()).isEqualTo("P1");
        assertThat(rows.get(0).get("quantity").decimalValue()).isEqualByComparingTo("10");
        assertThat(rows.get(1).get("quantity").decimalValue()).isEqualByComparingTo("2");
    }
}
