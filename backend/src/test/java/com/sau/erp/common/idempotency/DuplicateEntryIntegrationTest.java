package com.sau.erp.common.idempotency;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Virman, elle cari hareket ve stok girişinin iki kez yazılmaması (Idempotency-Key). Tahsilat: PaymentProtectionIntegrationTest. */
class DuplicateEntryIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("ck-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor DEPO = user("ck-depo", "DEPO");
    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String[] VKN = {"6501732180", "6502732189", "6503732188", "6504732187", "6505732186", "6506732185",
            "6507732184", "6508732183", "6509732182", "6510732189", "6511732188", "6512732187", "6513732186", "6514732185",
            "6515732184", "6516732183"};
    private static final String TRANSFERS = "/api/v1/treasury-accounts/transfers";
    private static final String MOVEMENTS = "/api/v1/stock/movements";
    /** Eşzamanlılık hatası her seferinde çıkmaz; bu yüzden senaryo birkaç tur çalışır. */
    private static final int ROUNDS = 5;

    @Autowired
    private JdbcTemplate jdbc;

    private final String key = UUID.randomUUID().toString();
    private int n;

    @BeforeEach
    void setUp() {
        n = SEQ.incrementAndGet();
    }

    // ------------------------------------------------------------------ virman

    @Test
    void virman_ayni_anahtarla_ikinci_kez_yazilmaz_ilk_virman_doner() throws Exception {
        long from = account("A");
        long to = account("B");
        var first = post(TRANSFERS, transfer(from, to, 250), MUHASEBE, key);
        var second = post(TRANSFERS, transfer(from, to, 250), MUHASEBE, key);

        assertThat(List.of(first.getStatus(), second.getStatus())).containsExactly(201, 201);
        assertThat(JsonPath.<String>read(text(second), "$.data.transferGroup"))
                .isNotBlank().isEqualTo(JsonPath.read(text(first), "$.data.transferGroup"));
        assertThat(balance(from)).isEqualByComparingTo("750");
        assertThat(balance(to)).isEqualByComparingTo("1250");
    }

    @Test
    void virman_ayni_anahtar_farkli_tutarla_409_alir() throws Exception {
        long from = account("A");
        long to = account("B");
        assertThat(post(TRANSFERS, transfer(from, to, 250), MUHASEBE, key).getStatus()).isEqualTo(201);

        assertConflict(post(TRANSFERS, transfer(from, to, 300), MUHASEBE, key));
        assertThat(balance(to)).isEqualByComparingTo("1250");
    }

    @Test
    void ayni_anahtarla_ayni_anda_gelen_iki_virman_tek_kayit_yazar() throws Exception {
        long from = account("A");
        long to = account("B");
        for (int i = 1; i <= ROUNDS; i++) {
            String k = UUID.randomUUID().toString();
            Callable<MockHttpServletResponse> job = () -> post(TRANSFERS, transfer(from, to, 10), MUHASEBE, k);
            assertThat(together(job, job)).extracting(MockHttpServletResponse::getStatus).containsExactly(201, 201);
            assertThat(balance(to)).isEqualByComparingTo(String.valueOf(1000 + 10 * i));
        }
    }

    // ------------------------------------------------------------------ elle cari hareket

    @Test
    void cari_hareket_ayni_anahtarla_ikinci_kez_yazilmaz_ilk_hareket_doner() throws Exception {
        long party = party(VKN[n - 1], "A");
        var first = post(transactions(party), transaction(400), MUHASEBE, key);
        var second = post(transactions(party), transaction(400), MUHASEBE, key);

        assertThat(List.of(first.getStatus(), second.getStatus())).containsExactly(201, 201);
        assertThat(id(second)).isEqualTo(id(first));
        assertThat(debt(party)).isEqualByComparingTo("400");
    }

    @Test
    void cari_hareket_ayni_anahtar_farkli_tutar_veya_cariyle_409_alir() throws Exception {
        long party = party(VKN[n - 1], "A");
        long other = party(VKN[n + 7], "B");
        assertThat(post(transactions(party), transaction(400), MUHASEBE, key).getStatus()).isEqualTo(201);

        assertConflict(post(transactions(party), transaction(500), MUHASEBE, key));
        assertConflict(post(transactions(other), transaction(400), MUHASEBE, key)); // cari yalnızca adreste farklı
        assertThat(debt(party)).isEqualByComparingTo("400");
        assertThat(debt(other)).isEqualByComparingTo("0");
    }

    // ------------------------------------------------------------------ stok girişi

    @Test
    void stok_girisi_ayni_anahtarla_ikinci_kez_yazilmaz_ilk_hareket_doner() throws Exception {
        Map<String, Object> body = movement(12);
        var first = post(MOVEMENTS, body, DEPO, key);
        var second = post(MOVEMENTS, body, DEPO, key);

        assertThat(List.of(first.getStatus(), second.getStatus())).containsExactly(201, 201);
        assertThat(JsonPath.<Map<String, Object>>read(text(second), "$.data"))
                .containsKeys("id", "productCode", "warehouseCode")
                .containsEntry("id", JsonPath.read(text(first), "$.data.id"));
        assertThat(stock(body)).isEqualByComparingTo("12");
    }

    @Test
    void stok_girisi_ayni_anahtar_farkli_miktarla_409_alir_hatali_istek_anahtari_tuketmez() throws Exception {
        Map<String, Object> body = movement(0);
        assertThat(post(MOVEMENTS, body, DEPO, key).getStatus()).isEqualTo(400);

        body.put("quantity", 12);
        assertThat(post(MOVEMENTS, body, DEPO, key).getStatus()).isEqualTo(201);

        body.put("quantity", 15);
        assertConflict(post(MOVEMENTS, body, DEPO, key));
        assertThat(stock(body)).isEqualByComparingTo("12");
    }

    // ------------------------------------------------------------------ yardımcılar

    private static void assertConflict(MockHttpServletResponse r) throws Exception {
        assertThat(r.getStatus()).isEqualTo(409);
        assertThat(JsonPath.<String>read(text(r), "$.error.message")).contains("farklı bilgilerle");
    }

    /** Açılışı 1.000 TL olan kasa. */
    private long account(String suffix) throws Exception {
        long account = id(post("/api/v1/treasury-accounts", Map.of("code", "CK-K" + n + suffix, "name", "Kasa " + n + suffix,
                "accountType", "CASH"), MUHASEBE, null));
        assertThat(post("/api/v1/treasury-accounts/" + account + "/movements", Map.of("movementType", "OPENING",
                "movementDate", "2026-12-01", "amount", 1000, "description", "Açılış"), MUHASEBE, null).getStatus()).isEqualTo(201);
        return account;
    }

    private static Map<String, Object> transfer(long from, long to, int amount) {
        return Map.of("fromAccountId", from, "toAccountId", to, "movementDate", "2026-12-01", "amount", amount);
    }

    private BigDecimal balance(long account) {
        return jdbc.queryForObject("select coalesce(sum(amount_in - amount_out), 0) from treasury_movement where treasury_account_id = ?",
                BigDecimal.class, account);
    }

    private long party(String vkn, String suffix) throws Exception {
        return id(post("/api/v1/parties", Map.of("code", "CK-C" + n + suffix, "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                "title", "Çift Kayıt " + n + suffix, "taxId", vkn), MUHASEBE, null));
    }

    private static String transactions(long party) {
        return "/api/v1/parties/" + party + "/transactions";
    }

    private static Map<String, Object> transaction(int amount) {
        return Map.of("sourceType", "OPENING", "side", "DEBIT", "txnDate", "2026-12-01", "amount", amount,
                "description", "Açılış");
    }

    private BigDecimal debt(long party) {
        return jdbc.queryForObject("select coalesce(sum(debit), 0) from party_transaction where party_id = ?",
                BigDecimal.class, party);
    }

    /** Yeni ürün ve depo için açılış hareketi. */
    private Map<String, Object> movement(int quantity) throws Exception {
        long warehouse = id(post("/api/v1/warehouses", Map.of("code", "CK-D" + n, "name", "Depo " + n), DEPO, null));
        long product = id(post("/api/v1/products", Map.of("code", "CK-U" + n, "name", "Ürün " + n, "productType", "GOODS",
                "unitId", definition("units", "code", "ADET"), "vatRateId", definition("vat-rates", "name", "KDV %20")), DEPO, null));
        return new HashMap<>(Map.of("productId", product, "warehouseId", warehouse, "movementType", "OPENING",
                "movementDate", "2026-12-01", "quantity", quantity, "unitCost", 5, "description", "Açılış"));
    }

    private long definition(String kind, String field, String value) throws Exception {
        String all = text(mvc.perform(get("/api/v1/definitions/" + kind).with(DEPO)).andReturn().getResponse());
        return ((Number) JsonPath.<List<Object>>read(all, "$.data[?(@." + field + " == '" + value + "')].id").get(0)).longValue();
    }

    private BigDecimal stock(Map<String, Object> movement) {
        return jdbc.queryForObject("select coalesce(sum(quantity), 0) from stock_movement where product_id = ?",
                BigDecimal.class, movement.get("productId"));
    }

    /** İki işi aynı anda başlatır. */
    private static List<MockHttpServletResponse> together(Callable<MockHttpServletResponse> a,
                                                          Callable<MockHttpServletResponse> b) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var running = List.of(a, b).stream().map(job -> pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return job.call();
            })).toList();
            return List.of(running.get(0).get(30, TimeUnit.SECONDS), running.get(1).get(30, TimeUnit.SECONDS));
        }
    }

    private MockHttpServletResponse post(String url, Object body, RequestPostProcessor as, String idempotencyKey) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as).contentType(MediaType.APPLICATION_JSON).content(toJson(body));
        if (idempotencyKey != null) {
            req.header(IdempotencyService.HEADER, idempotencyKey);
        }
        return mvc.perform(req).andReturn().getResponse();
    }

    private static String text(MockHttpServletResponse r) throws Exception {
        return r.getContentAsString(StandardCharsets.UTF_8);
    }

    private static long id(MockHttpServletResponse r) throws Exception {
        return ((Number) JsonPath.read(text(r), "$.data.id")).longValue();
    }
}
