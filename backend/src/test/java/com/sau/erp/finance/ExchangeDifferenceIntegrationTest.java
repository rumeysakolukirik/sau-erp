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
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Kur farkı (BR-27): 30 kurdan kesilen 120 USD'lik faturanın farklı kurdan kapanması. */
class ExchangeDifferenceIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("kf-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor SATIS = user("kf-satis", "SATIS");
    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String[] VKN = {"7258001101", "7258012219", "7258023325", "7258034432", "7258045547", "7258056656"};

    private int n;
    private long adet;
    private long usdCash;
    private long customer;

    @BeforeEach
    void setUp() throws Exception {
        n = SEQ.incrementAndGet();
        mvc.perform(get("/api/v1/me").with(MUHASEBE)).andExpect(status().isOk());
        String units = body(mvc.perform(get("/api/v1/definitions/units").with(MUHASEBE)));
        adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        usdCash = id(post("/api/v1/treasury-accounts", Map.of("code", "KF-KASA" + n, "name", "Dolar kasası " + n,
                "accountType", "CASH", "currencyCode", "USD"), MUHASEBE).andExpect(status().isCreated()));
        customer = id(post("/api/v1/parties", Map.of("code", "KF-M" + n, "partyRole", "BOTH", "legalType", "CORPORATE",
                "title", "Kur Farkı Müşteri " + n, "taxId", VKN[n - 1]), MUHASEBE).andExpect(status().isCreated()));
    }

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private static long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r), "$.data.id")).longValue();
    }

    /** 100 USD + %20 KDV = 120 USD, kur 30: cariye 3.600 TL borç. */
    private long invoice() throws Exception {
        long inv = id(post("/api/v1/invoices", Map.of("partyId", customer, "issueDate", "2098-01-10", "dueDate", "2098-02-10",
                "currencyCode", "USD", "exchangeRate", 30, "lines", List.of(Map.of("description", "Hizmet", "quantity", 1,
                        "unitId", adet, "unitPrice", 100, "vatRate", 20))), SATIS).andExpect(status().isCreated()));
        post("/api/v1/invoices/" + inv + "/approve", null, MUHASEBE).andExpect(status().isOk());
        return inv;
    }

    private Map<String, Object> payment(String direction, double amount, double rate, Long invoiceId, Double closed) {
        Map<String, Object> m = new HashMap<>(Map.of("direction", direction, "method", "CASH", "partyId", customer,
                "accountId", usdCash, "paymentDate", LocalDate.now().toString(), "amount", amount, "currencyCode", "USD",
                "exchangeRate", rate));
        if (invoiceId != null) {
            m.put("allocations", List.of(Map.of("invoiceId", invoiceId, "amount", closed)));
        }
        return m;
    }

    private double balance() throws Exception {
        return ((Number) JsonPath.read(body(mvc.perform(get("/api/v1/parties/" + customer).with(MUHASEBE))),
                "$.data.balance.balance")).doubleValue();
    }

    private long differenceId(long payment) throws Exception {
        return ((Number) JsonPath.read(body(mvc.perform(get("/api/v1/payments/" + payment).with(MUHASEBE))),
                "$.data.exchangeDifferences[0].id")).longValue();
    }

    private ResultActions decide(long payment, long difference, Map<String, Object> body, RequestPostProcessor as) throws Exception {
        return post("/api/v1/payments/" + payment + "/exchange-differences/" + difference + "/decision", body, as);
    }

    private int deskItems(long payment) throws Exception {
        String items = body(mvc.perform(get("/api/v1/work-items").with(MUHASEBE)));
        return JsonPath.<List<Object>>read(items, "$.data[?(@.type == 'EXCHANGE_DIFFERENCE' && @.link == '/finans/fisler/"
                + payment + "')]").size();
    }

    @Test
    void yuksek_kurdan_tahsilatta_fark_ayri_satir_yazilir_ve_cari_tl_sifirlanir() throws Exception {
        long inv = invoice();
        long pay = id(post("/api/v1/payments", payment("COLLECTION", 120, 35, inv, 120.0), MUHASEBE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.exchangeDifferences", hasSize(1)))
                .andExpect(jsonPath("$.data.exchangeDifferences[0].differenceTry").value(600.0))
                .andExpect(jsonPath("$.data.exchangeDifferences[0].decision").value("PENDING")));

        assertThat(balance()).isZero();
        String statement = body(mvc.perform(get("/api/v1/parties/" + customer + "/statement?from=2000-01-01&to=2099-12-31")
                .with(MUHASEBE)).andExpect(status().isOk()));
        assertThat(JsonPath.<List<Double>>read(statement, "$.data.lines[?(@.sourceType == 'EXCHANGE_DIFFERENCE')].debit"))
                .containsExactly(600.0);
        assertThat(deskItems(pay)).isEqualTo(1);
    }

    @Test
    void fatura_gerekmiyorsa_gerekce_zorunludur_ve_karar_bir_kez_verilir() throws Exception {
        long pay = id(post("/api/v1/payments", payment("COLLECTION", 120, 28, invoice(), 120.0), MUHASEBE)
                .andExpect(jsonPath("$.data.exchangeDifferences[0].differenceTry").value(-240.0)));
        long diff = differenceId(pay);
        assertThat(balance()).isZero();

        decide(pay, diff, Map.of("invoiceNeeded", true), SATIS).andExpect(status().isForbidden());
        decide(pay, diff, Map.of("invoiceNeeded", false), MUHASEBE).andExpect(status().isBadRequest());
        decide(pay, diff, Map.of("invoiceNeeded", false, "note", "Sözleşmede kur sabit"), MUHASEBE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.exchangeDifferences[0].decision").value("NO_INVOICE"))
                .andExpect(jsonPath("$.data.exchangeDifferences[0].decidedBy").exists());
        decide(pay, diff, Map.of("invoiceNeeded", true), MUHASEBE).andExpect(status().isUnprocessableEntity());

        assertThat(balance()).isZero();
        assertThat(deskItems(pay)).isZero();
    }

    @Test
    void fatura_gerekiyorsa_satir_geri_alinir_ve_fis_iptalinde_iki_kez_cevrilmez() throws Exception {
        long pay = id(post("/api/v1/payments", payment("COLLECTION", 120, 35, invoice(), 120.0), MUHASEBE));
        decide(pay, differenceId(pay), Map.of("invoiceNeeded", true), MUHASEBE).andExpect(status().isOk());
        assertThat(balance()).isEqualTo(-600.0); // aynı farkı kur farkı faturası borç yazacak

        post("/api/v1/payments/" + pay + "/cancel?reason=deneme", null, MUHASEBE).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.exchangeDifferences", hasSize(0)));
        assertThat(balance()).isEqualTo(3600.0);
    }

    @Test
    void kapama_kaldirilinca_fark_da_geri_alinir_sonradan_iptal_bakiyeyi_bozmaz() throws Exception {
        long inv = invoice();
        long pay = id(post("/api/v1/payments", payment("COLLECTION", 120, 35, null, null), MUHASEBE)
                .andExpect(jsonPath("$.data.exchangeDifferences", hasSize(0))));
        assertThat(balance()).isEqualTo(-600.0);

        String allocated = body(post("/api/v1/payments/" + pay + "/allocations", Map.of("auto", true), MUHASEBE)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.exchangeDifferences[0].invoiceId").value((int) inv)));
        assertThat(balance()).isZero();

        long allocation = ((Number) JsonPath.read(allocated, "$.data.allocations[0].id")).longValue();
        mvc.perform(MockMvcRequestBuilders.delete("/api/v1/payments/" + pay + "/allocations/" + allocation).with(MUHASEBE))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.exchangeDifferences", hasSize(0)));
        assertThat(balance()).isEqualTo(-600.0);

        post("/api/v1/payments/" + pay + "/cancel?reason=deneme", null, MUHASEBE).andExpect(status().isOk());
        assertThat(balance()).isEqualTo(3600.0);
    }

    @Test
    void iade_odemesinde_kur_yukselirse_fark_aleyhimizedir() throws Exception {
        long inv = invoice();
        long line = ((Number) JsonPath.read(body(mvc.perform(get("/api/v1/invoices/" + inv).with(MUHASEBE))),
                "$.data.lines[0].id")).longValue();
        long ret = id(post("/api/v1/invoices/" + inv + "/returns", Map.of("issueDate", "2098-01-10", "lines",
                List.of(Map.of("originalLineId", line, "quantity", 1))), MUHASEBE).andExpect(status().isCreated()));
        post("/api/v1/invoices/" + ret + "/approve", null, MUHASEBE).andExpect(status().isOk());
        post("/api/v1/payments", payment("COLLECTION", 120, 30, inv, 120.0), MUHASEBE).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.exchangeDifferences", hasSize(0))); // kur aynıysa fark satırı oluşmaz
        assertThat(balance()).isEqualTo(-3600.0);

        post("/api/v1/payments", payment("PAYMENT", 120, 35, ret, 120.0), MUHASEBE).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.exchangeDifferences[0].differenceTry").value(-600.0));
        assertThat(balance()).isZero();
    }
}
