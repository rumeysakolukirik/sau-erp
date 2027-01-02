package com.sau.erp.finance;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.radar.RadarRunner;
import com.sau.erp.radar.RadarScanService;
import com.sau.erp.support.IntegrationTestBase;
import org.assertj.core.api.SoftAssertions;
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
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Satış iadesi bağlı olduğu faturanın açık tutarından düşer: yaşlandırma, cari kart, Bugün Masası ve radar (KR-06).
 * Fatura yılı 2122 (yaşlandırma) ve 2019 (bugün itibarıyla vadesi geçmiş olmalı).
 */
class ReturnDeductionIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("id-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor SATIS = user("id-satis", "SATIS");
    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String[] VKN = {"3710020009", "3710030019", "3710040029", "3710050030", "3710060046", "3710070057"};

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private RadarRunner radar;

    private long adet;
    private long cash;
    private long customer;

    @BeforeEach
    void setUp() throws Exception {
        int n = SEQ.incrementAndGet();
        adet = ((Number) JsonPath.<List<Object>>read(read("/api/v1/definitions/units"),
                "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        cash = id(post("/api/v1/treasury-accounts", Map.of("code", "ID-KASA" + n, "name", "Kasa", "accountType", "CASH"), MUHASEBE));
        customer = id(post("/api/v1/parties", Map.of("code", "ID-M" + n, "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                "title", "İade Müşteri " + n, "taxId", VKN[n - 1]), MUHASEBE));
    }

    @Test
    void yaslandirma_onayli_iadeyi_faturadan_duser_taslagi_ve_sonraki_iadeyi_dusmez() throws Exception {
        long inv = invoice("2122-01-10", "2122-01-20", 100);          // 4 × 100 + KDV = 480
        long ret = draftReturn(inv, "2122-03-01", 1);                 // 120
        assertThat(aging("2122-03-15")).isEqualTo(480.0);

        approve(ret);
        assertThat(aging("2122-03-15")).isEqualTo(360.0);
        assertThat(aging("2122-02-28")).isEqualTo(480.0);             // iadeden önceki gün
        assertThat(balance("balance")).isEqualTo(360.0);

        approve(draftReturn(inv, "2122-03-02", 3));                   // tamamı iade
        assertThat(aging("2122-03-15")).isNull();
        assertThat(balance("balance")).isEqualTo(0.0);
    }

    @Test
    void parasi_geri_odenen_iade_ikinci_kez_dusulmez() throws Exception {
        long inv = invoice("2122-04-10", "2122-04-20", 100);
        long ret = draftReturn(inv, "2122-05-01", 1);
        approve(ret);
        pay("PAYMENT", "2122-05-10", ret, 120);

        assertThat(aging("2122-05-15")).isEqualTo(480.0);             // 120 TL nakit verildi, fatura yine 480 TL açık
        assertThat(aging("2122-05-05")).isEqualTo(360.0);             // para verilmeden önce
        assertThat(balance("balance")).isEqualTo(480.0);
    }

    @Test
    void odenmis_faturanin_iadesi_yaslandirmayi_eksiye_dusurmez() throws Exception {
        long paid = invoice("2122-06-10", "2122-06-20", 100);
        invoice("2122-06-11", "2122-06-21", 50);                      // 240, açık
        pay("COLLECTION", "2122-06-25", paid, 480);
        approve(draftReturn(paid, "2122-07-01", 1));

        assertThat(aging("2122-07-15")).isEqualTo(240.0);
    }

    @Test
    void cari_kart_bugun_masasi_ve_radar_iadeyi_duser() throws Exception {
        // Bugün Masası en büyük 20 alacağı gösterir; tutar bu yüzden büyüktür (4 × 10.000.000 + KDV = 48.000.000)
        long inv = invoice("2019-01-10", "2019-01-20", 10_000_000);
        approve(draftReturn(inv, "2019-02-01", 1));
        scanAsForgotten(inv);

        SoftAssertions each = new SoftAssertions();                   // biri bozulursa diğerleri de görünsün
        each.assertThat(balance("overdue")).as("cari kart").isEqualTo(36_000_000.0);
        each.assertThat(deskAmounts()).as("Bugün Masası").containsExactly(36_000_000.0);
        each.assertThat((BigDecimal) radarRow(inv).get("amount_try")).as("radar").isEqualByComparingTo("36000000");
        each.assertAll();

        approve(draftReturn(inv, "2019-02-02", 3));
        scanAsForgotten(inv);

        assertThat(balance("overdue")).isEqualTo(0.0);
        assertThat(deskAmounts()).isEmpty();
        assertThat(radarRow(inv)).containsEntry("status", "RESOLVED");
    }

    // ------------------------------------------------------------------ yardımcılar

    /** Faturanın son işlemini eskitir ve radarı çalıştırır (KR-06 yakın zamanda işlem görmüş faturayı saymaz). */
    private void scanAsForgotten(long invoice) {
        jdbc.update("update invoice_status_history set changed_at = now() - interval '40 days' where invoice_id = ?", invoice);
        assertThat(radar.run(RadarScanService.Trigger.MANUAL)).isTrue();
    }

    private Map<String, Object> radarRow(long invoice) {
        return jdbc.queryForMap("select status, amount_try from radar_finding where rule_code = 'KR-06' and doc_id = ?", invoice);
    }

    private List<Double> deskAmounts() throws Exception {
        return JsonPath.<List<Number>>read(read("/api/v1/work-items"), "$.data[?(@.type == 'OVERDUE' && @.link == '/cari/"
                + customer + "')].amountTry").stream().map(Number::doubleValue).toList();
    }

    /** Carinin yaşlandırma toplamı; raporda satırı yoksa null. */
    private Double aging(String asOf) throws Exception {
        List<Number> total = JsonPath.read(read("/api/v1/finance/aging?direction=COLLECTION&asOf=" + asOf),
                "$.data[?(@.partyId == " + customer + ")].total");
        return total.isEmpty() ? null : total.get(0).doubleValue();
    }

    private double balance(String field) throws Exception {
        return ((Number) JsonPath.read(read("/api/v1/parties/" + customer), "$.data.balance." + field)).doubleValue();
    }

    private long invoice(String issueDate, String dueDate, int unitPrice) throws Exception {
        long inv = id(post("/api/v1/invoices", Map.of("partyId", customer, "issueDate", issueDate, "dueDate", dueDate,
                "lines", List.of(Map.of("description", "Hizmet", "quantity", 4, "unitId", adet, "unitPrice", unitPrice,
                        "vatRate", 20))), SATIS));
        approve(inv);
        return inv;
    }

    private long draftReturn(long original, String issueDate, int quantity) throws Exception {
        Object line = JsonPath.read(read("/api/v1/invoices/" + original), "$.data.lines[0].id");
        return id(post("/api/v1/invoices/" + original + "/returns", Map.of("issueDate", issueDate,
                "lines", List.of(Map.of("originalLineId", line, "quantity", quantity))), SATIS));
    }

    private void approve(long invoice) throws Exception {
        MockHttpServletResponse r = post("/api/v1/invoices/" + invoice + "/approve", null, MUHASEBE);
        assertThat(r.getStatus()).as(text(r)).isEqualTo(200);
    }

    private void pay(String direction, String date, long invoice, int amount) throws Exception {
        if (direction.equals("PAYMENT")) {
            post("/api/v1/treasury-accounts/" + cash + "/movements", Map.of("movementType", "INCOME", "movementDate", date,
                    "amount", amount, "description", "Ödeme için giriş"), MUHASEBE);
        }
        Map<String, Object> body = new HashMap<>(Map.of("direction", direction, "method", "CASH", "partyId", customer,
                "accountId", cash, "paymentDate", date, "amount", amount));
        body.put("allocations", List.of(Map.of("invoiceId", invoice, "amount", amount)));
        id(post("/api/v1/payments", body, MUHASEBE));
    }

    private MockHttpServletResponse post(String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)))
                .andReturn().getResponse();
    }

    private String read(String url) throws Exception {
        return text(mvc.perform(get(url).with(MUHASEBE)).andReturn().getResponse());
    }

    private static String text(MockHttpServletResponse r) throws Exception {
        return r.getContentAsString(StandardCharsets.UTF_8);
    }

    private static long id(MockHttpServletResponse r) throws Exception {
        assertThat(r.getStatus()).as(text(r)).isEqualTo(201);
        return ((Number) JsonPath.read(text(r), "$.data.id")).longValue();
    }
}
