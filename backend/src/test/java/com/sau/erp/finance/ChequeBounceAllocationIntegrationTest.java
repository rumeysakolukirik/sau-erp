package com.sau.erp.finance;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2026-12-23 hata avı (finans) regresyon testleri:
 * karşılıksız çekle yapılan tahsilatın fatura kapaması, kur farkı ve geçmiş tarihli yaşlandırmada sonraki ödemeler.
 * Fatura yılları 2101-2104.
 */
class ChequeBounceAllocationIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("fb-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor SATIS = user("fb-satis", "SATIS");
    private static final RequestPostProcessor YONETICI = user("fb-yonetici", "YONETICI");
    private static final RequestPostProcessor DEPO = user("fb-depo", "DEPO");
    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String[] VKN = {"7391700013", "7391700021", "7391700039", "7391700046"};

    private int n;
    private long adet;
    private long cash;
    private long customer;

    @BeforeEach
    void setUp() throws Exception {
        n = SEQ.incrementAndGet();
        String units = body(mvc.perform(get("/api/v1/definitions/units").with(DEPO)));
        adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        cash = id(post("/api/v1/treasury-accounts", Map.of("code", "FB-KASA" + n, "name", "Kasa FB " + n,
                "accountType", "CASH"), MUHASEBE).andExpect(status().isCreated()));
        customer = id(post("/api/v1/parties", Map.of("code", "FB-M" + n, "partyRole", "CUSTOMER", "legalType",
                "CORPORATE", "title", "Karşılıksız Test Müşteri " + n, "taxId", VKN[n - 1]), MUHASEBE)
                .andExpect(status().isCreated()));
    }

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r), "$.data.id")).longValue();
    }

    /** 100 TL + %20 KDV = 120 TL'lik onaylı satış faturası. */
    private long invoice(String issueDate, String dueDate) throws Exception {
        long inv = id(post("/api/v1/invoices", Map.of("partyId", customer, "issueDate", issueDate, "dueDate", dueDate,
                "lines", List.of(Map.of("description", "Hizmet", "quantity", 1, "unitId", adet, "unitPrice", 100,
                        "vatRate", 20))), SATIS).andExpect(status().isCreated()));
        post("/api/v1/invoices/" + inv + "/approve", null, MUHASEBE).andExpect(status().isOk());
        return inv;
    }

    private Map<String, Object> payment(String method, Long accountId, double amount, String date) {
        Map<String, Object> m = new HashMap<>();
        m.put("direction", "COLLECTION");
        m.put("method", method);
        m.put("partyId", customer);
        if (accountId != null) m.put("accountId", accountId);
        m.put("paymentDate", date);
        m.put("amount", amount);
        return m;
    }

    @Test
    void karsiliksiz_cekle_kapanan_fatura_yeniden_acik_olur() throws Exception {
        int y = 2100 + n;
        long inv = invoice(y + "-01-10", y + "-02-10");

        Map<String, Object> c = payment("CHEQUE", null, 120, y + "-01-15");
        c.put("document", Map.of("serialNo", "FB-C-" + n, "bankName", "Halkbank", "dueDate", y + "-02-15"));
        c.put("allocations", List.of(Map.of("invoiceId", inv, "amount", 120)));
        String created = body(post("/api/v1/payments", c, MUHASEBE).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.allocatedAmount").value(120.0)));
        long pay = ((Number) JsonPath.read(created, "$.data.id")).longValue();
        long cheque = ((Number) JsonPath.read(created, "$.data.chequeId")).longValue();
        mvc.perform(get("/api/v1/parties/" + customer + "/open-invoices").with(MUHASEBE))
                .andExpect(jsonPath("$.data", empty()));

        post("/api/v1/cheques/" + cheque + "/bounce", Map.of("date", y + "-02-16"), MUHASEBE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("BOUNCED"));

        // Müşteri yeniden borçlu; fatura da yeniden açık olmalı
        mvc.perform(get("/api/v1/parties/" + customer).with(MUHASEBE))
                .andExpect(jsonPath("$.data.balance.balance").value(120.0));
        mvc.perform(get("/api/v1/parties/" + customer + "/open-invoices").with(MUHASEBE))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].invoiceId").value((int) inv))
                .andExpect(jsonPath("$.data[0].openAmount").value(120.0));
        mvc.perform(get("/api/v1/payments/" + pay).with(MUHASEBE))
                .andExpect(jsonPath("$.data.allocatedAmount").value(0.0));

        // Karşılıksız çekin fişi yeniden faturaya kapatılamaz
        post("/api/v1/payments/" + pay + "/allocations", Map.of("auto", true), MUHASEBE)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("karşılıksız")));

        // Müşteri nakit öderse fatura bu tahsilata kapanabilir
        Map<String, Object> nakit = payment("CASH", cash, 120, y + "-02-20");
        nakit.put("allocations", List.of(Map.of("invoiceId", inv, "amount", 120)));
        post("/api/v1/payments", nakit, MUHASEBE).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.allocatedAmount").value(120.0));
        mvc.perform(get("/api/v1/parties/" + customer + "/open-invoices").with(MUHASEBE))
                .andExpect(jsonPath("$.data", empty()));
    }

    @Test
    void gecmis_tarihli_yaslandirma_sonraki_odemeleri_dusmez() throws Exception {
        int y = 2100 + n;
        invoice(y + "-01-10", y + "-01-20");
        Map<String, Object> nakit = payment("CASH", cash, 120, y + "-03-01");
        nakit.put("autoAllocate", true);
        post("/api/v1/payments", nakit, MUHASEBE).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.allocatedAmount").value(120.0));

        // 15 Şubat itibarıyla fatura henüz ödenmemişti: 26 gün gecikmiş, 1-30 gün diliminde
        mvc.perform(get("/api/v1/finance/aging?direction=COLLECTION&asOf=" + y + "-02-15").with(YONETICI))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.partyId == " + customer + ")].days0to30").value(hasItem(120.0)));
        // 15 Mart itibarıyla ödenmiş: listede yok
        mvc.perform(get("/api/v1/finance/aging?direction=COLLECTION&asOf=" + y + "-03-15").with(YONETICI))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.partyId == " + customer + ")]", empty()));
    }

    @Test
    void karsiliksiz_doviz_cekinde_kur_farki_da_geri_alinir() throws Exception {
        int y = 2100 + n;
        // 120 USD, kur 30: cariye 3.600 TL borç. Çek kuru 35: 600 TL kur farkı doğar.
        long inv = id(post("/api/v1/invoices", Map.of("partyId", customer, "issueDate", y + "-01-10", "dueDate", y + "-02-10",
                "currencyCode", "USD", "exchangeRate", 30, "lines", List.of(Map.of("description", "Hizmet", "quantity", 1,
                        "unitId", adet, "unitPrice", 100, "vatRate", 20))), SATIS).andExpect(status().isCreated()));
        post("/api/v1/invoices/" + inv + "/approve", null, MUHASEBE).andExpect(status().isOk());
        Map<String, Object> c = payment("CHEQUE", null, 120, y + "-01-15");
        c.put("currencyCode", "USD");
        c.put("exchangeRate", 35);
        c.put("document", Map.of("serialNo", "FB-USD-" + n, "bankName", "Halkbank", "dueDate", y + "-02-15"));
        c.put("allocations", List.of(Map.of("invoiceId", inv, "amount", 120)));
        String created = body(post("/api/v1/payments", c, MUHASEBE).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.exchangeDifferences[0].differenceTry").value(600.0)));
        long cheque = ((Number) JsonPath.read(created, "$.data.chequeId")).longValue();
        mvc.perform(get("/api/v1/parties/" + customer).with(MUHASEBE))
                .andExpect(jsonPath("$.data.balance.balance").value(0.0));

        post("/api/v1/cheques/" + cheque + "/bounce", Map.of("date", y + "-02-16"), MUHASEBE).andExpect(status().isOk());

        // Müşteri yalnızca faturanın TL karşılığını borçlu; kur farkı kalsaydı 4.200 TL görünürdü
        mvc.perform(get("/api/v1/parties/" + customer).with(MUHASEBE))
                .andExpect(jsonPath("$.data.balance.balance").value(3600.0));
        mvc.perform(get("/api/v1/parties/" + customer + "/open-invoices").with(MUHASEBE))
                .andExpect(jsonPath("$.data[0].openAmount").value(120.0));
    }

    @Test
    void karsiliksiz_isaretleme_ile_kapama_ayni_anda_gelirse_kapama_kalmaz() throws Exception {
        int y = 2100 + n;
        invoice(y + "-01-10", y + "-02-10");
        for (int round = 0; round < 5; round++) {
            Map<String, Object> c = payment("CHEQUE", null, 120, y + "-01-15");
            c.put("document", Map.of("serialNo", "FB-E-" + round, "bankName", "Halkbank", "dueDate", y + "-02-15"));
            String created = body(post("/api/v1/payments", c, MUHASEBE).andExpect(status().isCreated()));
            long pay = ((Number) JsonPath.read(created, "$.data.id")).longValue();
            long cheque = ((Number) JsonPath.read(created, "$.data.chequeId")).longValue();

            CyclicBarrier start = new CyclicBarrier(2);
            try (var pool = Executors.newFixedThreadPool(2)) {
                var bounce = pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return post("/api/v1/cheques/" + cheque + "/bounce", Map.of("date", y + "-02-16"), MUHASEBE)
                            .andReturn().getResponse().getStatus();
                });
                var allocate = pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return post("/api/v1/payments/" + pay + "/allocations", Map.of("auto", true), MUHASEBE)
                            .andReturn().getResponse().getStatus();
                });
                assertThat(bounce.get(30, TimeUnit.SECONDS)).isEqualTo(200);
                assertThat(allocate.get(30, TimeUnit.SECONDS)).isIn(200, 422);
            }
            mvc.perform(get("/api/v1/payments/" + pay).with(MUHASEBE))
                    .andExpect(jsonPath("$.data.allocatedAmount").value(0.0));
        }
    }
}
