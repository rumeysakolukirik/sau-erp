package com.sau.erp.finance;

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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Tahsilatın iki kez yazılmaması (Idempotency-Key) ve eşzamanlı kapamada fişin aşılmaması (BR-10). Fatura yılı 2099. */
class PaymentProtectionIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("tk-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor MUHASEBE_2 = user("tk-muhasebe2", "MUHASEBE");
    private static final RequestPostProcessor SATIS = user("tk-satis", "SATIS");
    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String[] VKN = {"7128401154", "7228402154", "7328403151", "7428404158", "7528405154", "7628406152", "7728407156", "7828408154"};
    /** Eşzamanlılık hatası her seferinde çıkmaz; bu yüzden senaryolar birkaç tur çalışır. */
    private static final int ROUNDS = 5;

    @Autowired
    private JdbcTemplate jdbc;

    private long adet;
    private long cash;
    private long customer;

    @BeforeEach
    void setUp() throws Exception {
        int n = SEQ.incrementAndGet();
        String units = mvc.perform(get("/api/v1/definitions/units").with(SATIS)).andReturn().getResponse().getContentAsString();
        adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        cash = id(post("/api/v1/treasury-accounts", Map.of("code", "TK-KASA" + n, "name", "Kasa " + n,
                "accountType", "CASH"), MUHASEBE, null));
        customer = id(post("/api/v1/parties", Map.of("code", "TK-M" + n, "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                "title", "Tahsilat Müşteri " + n, "taxId", VKN[n - 1]), MUHASEBE, null));
    }

    @Test
    void ayni_anahtarla_ikinci_istek_yeni_fis_acmaz_ilk_fisi_doner() throws Exception {
        String key = UUID.randomUUID().toString();
        var first = post("/api/v1/payments", payment(125.5), MUHASEBE, key);
        var second = post("/api/v1/payments", payment(125.5), MUHASEBE, key);

        assertThat(first.getStatus()).isEqualTo(201);
        assertThat(second.getStatus()).isEqualTo(201);
        assertThat(id(second)).isEqualTo(id(first));
        assertThat(paymentCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select sum(credit) from party_transaction where party_id = ?", BigDecimal.class,
                customer)).isEqualByComparingTo("125.5");
    }

    @Test
    void ayni_anahtar_farkli_bilgi_veya_kullaniciyla_reddedilir() throws Exception {
        String key = UUID.randomUUID().toString();
        assertThat(post("/api/v1/payments", payment(100), MUHASEBE, key).getStatus()).isEqualTo(201);

        for (var other : List.of(post("/api/v1/payments", payment(200), MUHASEBE, key),
                post("/api/v1/payments", payment(100), MUHASEBE_2, key))) {
            assertThat(other.getStatus()).isEqualTo(409);
            assertThat(JsonPath.<String>read(text(other), "$.error.code")).isEqualTo("CONFLICT");
            assertThat(JsonPath.<String>read(text(other), "$.error.message")).contains("farklı bilgilerle");
        }
        assertThat(post("/api/v1/payments", payment(100), MUHASEBE, "kisa").getStatus()).isEqualTo(400);
        assertThat(paymentCount()).isEqualTo(1);
    }

    @Test
    void kayit_hata_alirsa_anahtar_serbest_kalir() throws Exception {
        String key = UUID.randomUUID().toString();
        Map<String, Object> wrong = payment(100);
        wrong.put("method", "BANK_TRANSFER"); // kasa hesabıyla havale yapılamaz

        assertThat(post("/api/v1/payments", wrong, MUHASEBE, key).getStatus()).isEqualTo(400);
        assertThat(post("/api/v1/payments", payment(100), MUHASEBE, key).getStatus()).isEqualTo(201);
        assertThat(paymentCount()).isEqualTo(1);
    }

    @Test
    void ayni_anahtarla_ayni_anda_gelen_istekler_tek_fis_yazar() throws Exception {
        for (int i = 1; i <= ROUNDS; i++) {
            String key = UUID.randomUUID().toString();
            var responses = together(() -> post("/api/v1/payments", payment(10), MUHASEBE, key),
                    () -> post("/api/v1/payments", payment(10), MUHASEBE, key));

            assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactly(201, 201);
            assertThat(id(responses.get(0))).isEqualTo(id(responses.get(1)));
            assertThat(paymentCount()).isEqualTo(i);
        }
    }

    @Test
    void es_zamanli_iki_kapama_fis_tutarini_asamaz() throws Exception {
        long inv1 = invoice();
        long inv2 = invoice();
        for (int i = 0; i < ROUNDS; i++) {
            long pay = id(post("/api/v1/payments", payment(5), MUHASEBE, null));
            var responses = together(() -> allocate(pay, List.of(line(inv1, 5))), () -> allocate(pay, List.of(line(inv2, 5))));

            assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(200, 400);
            assertThat(allocated("payment_id", pay)).isEqualByComparingTo("5");
        }
    }

    @Test
    void es_zamanli_otomatik_kapama_ayni_faturayi_iki_kez_kapatmaz() throws Exception {
        long inv = invoice(); // 120 TL
        long pay1 = id(post("/api/v1/payments", payment(100), MUHASEBE, null));
        long pay2 = id(post("/api/v1/payments", payment(100), MUHASEBE, null));
        Map<String, Object> auto = Map.of("auto", true);
        var responses = together(() -> post("/api/v1/payments/" + pay1 + "/allocations", auto, MUHASEBE, null),
                () -> post("/api/v1/payments/" + pay2 + "/allocations", auto, MUHASEBE, null));

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactly(200, 200);
        assertThat(allocated("invoice_id", inv)).isEqualByComparingTo("120");
    }

    @Test
    void iki_fis_ayni_faturalari_ters_sirayla_kapatinca_kilitlenmez() throws Exception {
        List<Map<String, Object>> forward = new ArrayList<>();
        for (int i = 0; i < 10; i++) {   // çok fatura, iki isteğin kilitleri iç içe geçsin diye
            forward.add(line(invoice(), 1));
        }
        for (int i = 0; i < ROUNDS; i++) {
            long pay1 = id(post("/api/v1/payments", payment(10), MUHASEBE, null));
            long pay2 = id(post("/api/v1/payments", payment(10), MUHASEBE, null));
            var responses = together(() -> allocate(pay1, forward), () -> allocate(pay2, forward.reversed()));

            assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactly(200, 200);
            assertThat(allocated("payment_id", pay1)).isEqualByComparingTo("10");
            assertThat(allocated("payment_id", pay2)).isEqualByComparingTo("10");
        }
    }

    // ------------------------------------------------------------------ yardımcılar

    /** İki işi aynı anda başlatır. */
    @SafeVarargs
    private static List<MockHttpServletResponse> together(Callable<MockHttpServletResponse>... jobs) throws Exception {
        CyclicBarrier start = new CyclicBarrier(jobs.length);
        try (ExecutorService pool = Executors.newFixedThreadPool(jobs.length)) {
            List<Future<MockHttpServletResponse>> running = new ArrayList<>();
            for (var job : jobs) {
                running.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return job.call();
                }));
            }
            List<MockHttpServletResponse> done = new ArrayList<>();
            for (var f : running) {
                done.add(f.get(30, TimeUnit.SECONDS));
            }
            return done;
        }
    }

    private MockHttpServletResponse post(String url, Object body, RequestPostProcessor as, String key) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as);
        if (key != null) {
            req.header("Idempotency-Key", key);
        }
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)))
                .andReturn().getResponse();
    }

    private MockHttpServletResponse allocate(long payment, List<Map<String, Object>> lines) throws Exception {
        return post("/api/v1/payments/" + payment + "/allocations", Map.of("allocations", lines), MUHASEBE, null);
    }

    private static Map<String, Object> line(long invoice, int amount) {
        return Map.of("invoiceId", invoice, "amount", amount);
    }

    private static String text(MockHttpServletResponse r) throws Exception {
        return r.getContentAsString(StandardCharsets.UTF_8);
    }

    private static long id(MockHttpServletResponse r) throws Exception {
        return ((Number) JsonPath.read(text(r), "$.data.id")).longValue();
    }

    private Map<String, Object> payment(double amount) {
        return new HashMap<>(Map.of("direction", "COLLECTION", "method", "CASH", "partyId", customer, "accountId", cash,
                "paymentDate", "2026-12-01", "amount", amount));
    }

    /** 100 TL + %20 KDV = 120 TL'lik onaylı satış faturası. */
    private long invoice() throws Exception {
        long inv = id(post("/api/v1/invoices", Map.of("partyId", customer, "issueDate", "2099-01-10", "dueDate", "2099-02-10",
                "lines", List.of(Map.of("description", "Hizmet", "quantity", 1, "unitId", adet, "unitPrice", 100,
                        "vatRate", 20))), SATIS, null));
        assertThat(post("/api/v1/invoices/" + inv + "/approve", null, MUHASEBE, null).getStatus()).isEqualTo(200);
        return inv;
    }

    private int paymentCount() {
        return jdbc.queryForObject("select count(*) from payment where party_id = ?", Integer.class, customer);
    }

    private BigDecimal allocated(String column, long id) {
        return jdbc.queryForObject("select coalesce(sum(amount), 0) from payment_allocation where " + column + " = ?",
                BigDecimal.class, id);
    }
}
