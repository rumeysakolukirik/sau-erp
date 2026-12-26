package com.sau.erp.radar;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.inbox.UblTestDocuments;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kaçak Radarı ve maliyet uçtan uca. Belgeler API ile oluşturulur, gerekirse tarihleri SQL ile geçmişe alınır.
 * Veritabanı ortak olduğu için her test yalnızca kendi belgesinin bulgusuna bakar.
 */
class RadarIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("rd-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor YONETICI = user("rd-yonetici", "YONETICI");
    private static final RequestPostProcessor SATIS = user("rd-satis", "SATIS");
    private static final RequestPostProcessor DEPO = user("rd-depo", "DEPO");
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Istanbul"));
    /** Faturalar kendi yılının serisinde kesilir (BR-04 diğer testleri etkilemesin). */
    private static final String SERIES_DAY = "2095-01-01";
    private static final String[] VKN = {"7223450005", "7223450013", "7223450021", "7223450039", "7223450046",
            "7223450054", "7223450062", "7223450070", "7223450088", "7223450097"};
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private RadarRunner runner;

    private int n;
    private String vkn;
    private long party;
    private long warehouse;
    private long product;
    private int documents;

    @BeforeEach
    void setUp() throws Exception {
        n = SEQ.incrementAndGet();
        vkn = VKN[n - 1];
        String units = body(call("GET", "/api/v1/definitions/units", null, DEPO));
        long adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        String vats = body(call("GET", "/api/v1/definitions/vat-rates", null, DEPO));
        long kdv = ((Number) JsonPath.<List<Object>>read(vats, "$.data[?(@.name == 'KDV %20')].id").get(0)).longValue();
        party = id(call("POST", "/api/v1/parties", Map.of("code", "RD-C" + n, "partyRole", "BOTH", "legalType", "CORPORATE",
                "title", "Radar Ticaret " + n, "taxId", vkn, "taxOffice", "Sakarya"), MUHASEBE).andExpect(status().isCreated()));
        warehouse = id(call("POST", "/api/v1/warehouses", Map.of("code", "RD-W" + n, "name", "Radar depo " + n), DEPO));
        product = id(call("POST", "/api/v1/products", Map.of("code", "RD-P" + n, "name", "Radar ürün " + n, "productType", "GOODS",
                "unitId", adet, "vatRateId", kdv, "salesPrice", 200), DEPO).andExpect(status().isCreated()));
    }

    // ------------------------------------------------------------------ yardımcılar

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions call(String method, String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private static long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r), "$.data.id")).longValue();
    }

    private void scan() {
        assertThat(runner.run(RadarScanService.Trigger.MANUAL)).isTrue();
    }

    private void opening(String quantity, String cost, LocalDate day) throws Exception {
        call("POST", "/api/v1/stock/movements", Map.of("productId", product, "warehouseId", warehouse, "movementType", "OPENING",
                "movementDate", day.toString(), "quantity", quantity, "unitCost", cost, "description", "Açılış"), DEPO).andExpect(status().isCreated());
    }

    private long receive(String invoiceNo, String quantity, String price) throws Exception {
        return id(call("POST", "/api/v1/inbox/e-invoices", Map.of("xml", UblTestDocuments.incoming(vkn, "Radar Ticaret " + n,
                invoiceNo, InvoiceProfile.TEMELFATURA, "RD-P" + n, quantity, price)), MUHASEBE).andExpect(status().isCreated()));
    }

    /** Kayda alınmış alış faturası; gelen belgenin kimliğini döner. */
    private long purchase(LocalDate day, String quantity, String price) throws Exception {
        documents++;
        long doc = receive("P" + n + documents + "X2027" + "ABCDEFGHI".charAt(documents) + "0" + documents * 111, quantity, price);
        call("POST", "/api/v1/inbox/" + doc + "/accept", null, YONETICI).andExpect(status().isOk());
        call("POST", "/api/v1/inbox/" + doc + "/register", Map.of("warehouseId", warehouse), MUHASEBE).andExpect(status().isOk());
        jdbc.update("update invoice set issue_date = ? where inbox_document_id = ?", day, doc);
        jdbc.update("update stock_movement set movement_date = ? where invoice_line_id in (select l.id from invoice_line l "
                + "join invoice i on i.id = l.invoice_id where i.inbox_document_id = ?)", day, doc);
        return doc;
    }

    private long draft(String quantity, String price) throws Exception {
        return id(call("POST", "/api/v1/invoices", Map.of("partyId", party, "issueDate", SERIES_DAY, "warehouseId", warehouse,
                "lines", List.of(Map.of("productId", product, "quantity", quantity, "unitPrice", price))), SATIS)
                .andExpect(status().isCreated()));
    }

    private long sale(LocalDate day, LocalDate due, String quantity, String price) throws Exception {
        long inv = draft(quantity, price);
        call("POST", "/api/v1/invoices/" + inv + "/approve", null, YONETICI).andExpect(status().isOk());
        backdate(inv, day, due);
        return inv;
    }

    private void backdate(long invoice, LocalDate day, LocalDate due) {
        jdbc.update("update invoice set issue_date = ?, due_date = ? where id = ?", day, due, invoice);
        jdbc.update("update stock_movement set movement_date = ? where invoice_line_id in "
                + "(select id from invoice_line where invoice_id = ?)", day, invoice);
    }

    private long despatch(LocalDate day, String purpose) throws Exception {
        Map<String, Object> b = new HashMap<>(Map.of("direction", "OUT", "partyId", party, "warehouseId", warehouse,
                "despatchDate", day.toString(), "lines", List.of(Map.of("productId", product, "quantity", 2))));
        b.put("purpose", purpose);
        long d = id(call("POST", "/api/v1/despatches", b, DEPO).andExpect(status().isCreated()));
        call("POST", "/api/v1/despatches/" + d + "/approve", null, DEPO).andExpect(status().isOk());
        return d;
    }

    private Map<String, Object> finding(String rule, String docType, long docId) {
        List<Map<String, Object>> rows = jdbc.queryForList("select id, status, minor, amount_try, detail, due_date, closed_by "
                + "from radar_finding where rule_code = ? and doc_type = ? and doc_id = ?", rule, docType, docId);
        assertThat(rows).as("%s bulgusu %s#%s", rule, docType, docId).hasSizeLessThanOrEqualTo(1);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static String amount(Map<String, Object> finding) {
        return finding.get("amount_try").toString();
    }

    // ------------------------------------------------------------------ maliyet

    @Test
    void ortalama_maliyet_kar_marji_ve_maliyet_alti_uyarisi_satis_rolu_maliyeti_gormez() throws Exception {
        purchase(TODAY.minusDays(30), "10", "100");
        purchase(TODAY.minusDays(20), "10", "120");
        call("GET", "/api/v1/products/" + product + "/cost", null, MUHASEBE).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.averageCost").value(110.0))
                .andExpect(jsonPath("$.data.lastPurchasePrice").value(120.0))
                .andExpect(jsonPath("$.data.stockValue").value(2200.0));
        call("GET", "/api/v1/products/" + product + "/cost", null, SATIS).andExpect(status().isForbidden());

        long inv = draft("4", "90");
        call("GET", "/api/v1/invoices/" + inv + "/cost-check", null, MUHASEBE)
                .andExpect(jsonPath("$.data.belowCost").value(true))
                .andExpect(jsonPath("$.data.totalDifferenceTry").value(80.0))
                .andExpect(jsonPath("$.data.lines[0].averageCost").value(110.0));
        String forSales = body(call("GET", "/api/v1/invoices/" + inv + "/cost-check", null, SATIS)
                .andExpect(jsonPath("$.data.belowCost").value(true)));
        assertThat(forSales).doesNotContain("averageCost", "lastPurchasePrice", "differenceTry", "110", "DifferenceTry");

        long ok = sale(TODAY.minusDays(5), TODAY.plusDays(20), "10", "160");
        long line = jdbc.queryForObject("select id from invoice_line where invoice_id = ?", Long.class, ok);
        long ret = id(call("POST", "/api/v1/invoices/" + ok + "/returns", Map.of("issueDate", SERIES_DAY,
                "lines", List.of(Map.of("originalLineId", line, "quantity", 4))), SATIS).andExpect(status().isCreated()));
        call("POST", "/api/v1/invoices/" + ret + "/approve", null, YONETICI).andExpect(status().isOk());
        backdate(ret, TODAY.minusDays(4), TODAY.minusDays(4));
        // Net 6 adet: satış 960, maliyet 660, kâr 300
        String margins = body(call("GET", "/api/v1/reports/margins?groupBy=product&from=" + TODAY.minusDays(6) + "&to=" + TODAY, null, YONETICI)
                .andExpect(status().isOk()));
        Map<String, Object> row = JsonPath.<List<Map<String, Object>>>read(margins, "$.data[?(@.key == 'RD-P" + n + "')]").get(0);
        assertThat(((Number) row.get("netAmount")).doubleValue()).isEqualTo(960);
        assertThat(((Number) row.get("profit")).doubleValue()).isEqualTo(300);
        assertThat(((Number) row.get("marginPercent")).doubleValue()).isEqualTo(31.3);
        call("GET", "/api/v1/reports/margins?from=" + TODAY + "&to=" + TODAY, null, SATIS).andExpect(status().isForbidden());

        String movements = body(call("GET", "/api/v1/stock/movements?productId=" + product, null, SATIS).andExpect(status().isOk()));
        assertThat(JsonPath.<List<Object>>read(movements, "$.data.items[?(@.unitCost)]")).isEmpty();
    }

    @Test
    void irsaliyeyle_gelen_malin_maliyeti_stok_girissiz_faturadan_bulunur() throws Exception {
        long in = id(call("POST", "/api/v1/despatches", Map.of("direction", "IN", "despatchNo", "TED-" + n, "partyId", party,
                "warehouseId", warehouse, "despatchDate", TODAY.minusDays(2).toString(),
                "lines", List.of(Map.of("productId", product, "quantity", 5))), DEPO).andExpect(status().isCreated()));
        call("POST", "/api/v1/despatches/" + in + "/approve", null, DEPO).andExpect(status().isOk());
        call("GET", "/api/v1/products/" + product + "/cost", null, MUHASEBE)
                .andExpect(jsonPath("$.data.averageCost").doesNotExist());

        long doc = receive("IRSLI2027000000" + n, "5", "70");
        call("POST", "/api/v1/inbox/" + doc + "/accept", null, MUHASEBE).andExpect(status().isOk());
        call("POST", "/api/v1/inbox/" + doc + "/register", Map.of("receiveStock", false), MUHASEBE).andExpect(status().isOk());
        call("GET", "/api/v1/products/" + product + "/cost", null, MUHASEBE)
                .andExpect(jsonPath("$.data.averageCost").value(70.0)).andExpect(jsonPath("$.data.quantity").value(5.0));
    }

    // ------------------------------------------------------------------ kurallar

    @Test
    void faturasiz_irsaliye_tekrar_taramada_cogalmaz_taslak_hazirlanir_fatura_onaylaninca_kapanir() throws Exception {
        opening("20", "50", TODAY.minusDays(20));
        long late = despatch(TODAY.minusDays(6), "SALE");
        long fresh = despatch(TODAY.minusDays(1), "SALE");
        long sample = despatch(TODAY.minusDays(6), "SAMPLE");
        scan();
        String before = jdbc.queryForList("select finding_key, status, amount_try from radar_finding order by id").toString();
        scan();
        assertThat(jdbc.queryForList("select finding_key, status, amount_try from radar_finding order by id").toString()).isEqualTo(before);

        Map<String, Object> f = finding("KR-01", "DESPATCH", late);
        assertThat(f.get("status")).isEqualTo("OPEN");
        assertThat(amount(f)).isEqualTo("400.00");
        assertThat(f.get("due_date").toString()).isEqualTo(TODAY.plusDays(1).toString());
        assertThat(finding("KR-01", "DESPATCH", fresh)).isNull();
        assertThat(finding("KR-01", "DESPATCH", sample)).isNull();

        String url = "/api/v1/radar/findings/" + f.get("id") + "/invoice-draft";
        call("POST", url, null, YONETICI).andExpect(status().isForbidden());
        long inv = ((Number) JsonPath.read(body(call("POST", url, null, MUHASEBE).andExpect(status().isCreated())), "$.data.invoiceId")).longValue();
        assertThat(((Number) JsonPath.read(body(call("POST", url, null, MUHASEBE)), "$.data.invoiceId")).longValue()).isEqualTo(inv);
        assertThat(jdbc.queryForObject("select count(*) from party_transaction where invoice_id = ?", Long.class, inv)).isZero();
        scan();
        assertThat(finding("KR-01", "DESPATCH", late).get("status")).isEqualTo("IN_REVIEW");

        jdbc.update("update invoice set issue_date = ?::date, due_date = ?::date where id = ?", SERIES_DAY, SERIES_DAY, inv);
        call("POST", "/api/v1/invoices/" + inv + "/approve", null, YONETICI).andExpect(status().isOk());
        scan();
        assertThat(finding("KR-01", "DESPATCH", late)).containsEntry("status", "RESOLVED").containsEntry("closed_by", null);
    }

    @Test
    void sessiz_zam_once_izlenir_surerse_acilir_kapatilan_fiyat_yeniden_alarm_vermez() throws Exception {
        purchase(TODAY.minusDays(60), "10", "100");
        long second = purchase(TODAY.minusDays(40), "10", "120");
        scan();
        assertThat(finding("KR-02", "INBOX", second)).containsEntry("status", "WATCHING").containsEntry("minor", true);

        long third = purchase(TODAY.minusDays(20), "40", "121");
        scan();
        assertThat(finding("KR-02", "INBOX", second)).isNull();   // aynı bulgu, kanıt belgesi son alış oldu
        Map<String, Object> f = finding("KR-02", "INBOX", third);
        assertThat(f).containsEntry("status", "OPEN").containsEntry("minor", false);
        assertThat((String) f.get("detail")).contains("Radar Ticaret", "art arda 2 alışta");

        call("GET", "/api/v1/work-items", null, MUHASEBE)
                .andExpect(jsonPath("$.data[*].link", hasItem("/radar?bulgu=" + f.get("id"))));
        call("POST", "/api/v1/radar/findings/" + f.get("id") + "/resolve", Map.of("note", " "), MUHASEBE).andExpect(status().isBadRequest());
        call("POST", "/api/v1/radar/findings/" + f.get("id") + "/resolve", Map.of("note", "Fark faturası alındı",
                "recoveredTry", 350), MUHASEBE).andExpect(status().isOk()).andExpect(jsonPath("$.data.recoveredTry").value(350.0));
        long fourth = purchase(TODAY.minusDays(5), "10", "121");
        scan();
        assertThat(finding("KR-02", "INBOX", third)).containsEntry("status", "RESOLVED");
        assertThat(finding("KR-02", "INBOX", fourth)).isNull();
        call("GET", "/api/v1/radar/summary", null, YONETICI).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.gains[0].recoveredTry").value(350.0))
                .andExpect(jsonPath("$.data.overdueScan").value(false));
    }

    @Test
    void zararina_satis_ve_yerine_koyma_zarari_iade_edilince_kapanir() throws Exception {
        purchase(TODAY.minusDays(30), "10", "100");
        purchase(TODAY.minusDays(25), "10", "140");
        long replacement = sale(TODAY.minusDays(3), TODAY.plusDays(30), "10", "130");
        long loss = sale(TODAY.minusDays(2), TODAY.plusDays(30), "8", "50");
        scan();
        assertThat(finding("KR-03", "INVOICE", replacement)).containsEntry("minor", true)
                .satisfies(f -> assertThat(amount(f)).isEqualTo("100.00"))
                .satisfies(f -> assertThat((String) f.get("detail")).contains("yerine koyma zararı"));
        Map<String, Object> f = finding("KR-03", "INVOICE", loss);
        assertThat(amount(f)).isEqualTo("560.00");   // (120 − 50) × 8

        // Küçük tutarlı fiyat bulgusu yalnızca istenince listelenir
        String all = body(call("GET", "/api/v1/radar/findings?rule=KR-03&includeMinor=true&size=100", null, MUHASEBE));
        String large = body(call("GET", "/api/v1/radar/findings?rule=KR-03&size=100", null, MUHASEBE));
        assertThat(JsonPath.<List<Integer>>read(all, "$.data.items[*].docId")).contains((int) replacement, (int) loss);
        assertThat(JsonPath.<List<Integer>>read(large, "$.data.items[*].docId")).contains((int) loss).doesNotContain((int) replacement);

        call("POST", "/api/v1/invoices/" + loss + "/cancel?reason=Fiyat", null, MUHASEBE).andExpect(status().isOk());
        scan();
        assertThat(finding("KR-03", "INVOICE", loss)).containsEntry("status", "RESOLVED");
    }

    @Test
    void benzer_mukerrer_fatura_bulunur_reddedilince_kapanir() throws Exception {
        long first = receive("MUK2027000000123", "10", "300");
        long second = receive("MUK2027000000132", "10", "300");
        long different = receive("MUK2027000000987", "10", "301");
        scan();
        assertThat(finding("KR-04", "INBOX", second)).satisfies(f -> assertThat(amount(f)).isEqualTo("3600.00"));
        assertThat(finding("KR-04", "INBOX", first)).isNull();
        assertThat(finding("KR-04", "INBOX", different)).isNull();
        call("POST", "/api/v1/inbox/" + second + "/reject", Map.of("reason", "Mükerrer", "objectionMethod", "KEP",
                "objectionReference", "K-1", "objectionDate", TODAY.toString()), YONETICI).andExpect(status().isOk());
        scan();
        assertThat(finding("KR-04", "INBOX", second)).containsEntry("status", "RESOLVED");
    }

    @Test
    void unutulan_alacak_ve_bosta_tahsilat_avans_isaretlenince_kapanir() throws Exception {
        opening("100", "10", TODAY.minusDays(90));
        long forgotten = sale(TODAY.minusDays(60), TODAY.minusDays(30), "1", "1000");
        long recent = sale(TODAY.minusDays(60), TODAY.minusDays(30), "1", "1000");
        jdbc.update("update invoice_status_history set changed_at = now() - interval '40 days' where invoice_id = ?", forgotten);
        long cash = id(call("POST", "/api/v1/treasury-accounts", Map.of("code", "RD-K" + n, "name", "Radar kasa", "accountType", "CASH",
                "currencyCode", "TRY"), MUHASEBE).andExpect(status().isCreated()));
        long payment = id(call("POST", "/api/v1/payments", Map.of("direction", "COLLECTION", "method", "CASH", "partyId", party,
                "accountId", cash, "paymentDate", TODAY.minusDays(1).toString(), "amount", 750), MUHASEBE).andExpect(status().isCreated()));
        scan();
        assertThat(finding("KR-06", "INVOICE", forgotten)).satisfies(f -> assertThat(amount(f)).isEqualTo("1200.00"));
        assertThat(finding("KR-06", "INVOICE", recent)).isNull();
        assertThat(finding("KR-07", "PAYMENT", payment)).satisfies(f -> assertThat(amount(f)).isEqualTo("750.00"));

        call("PUT", "/api/v1/payments/" + payment + "/advance?value=true", null, SATIS).andExpect(status().isForbidden());
        call("PUT", "/api/v1/payments/" + payment + "/advance?value=true", null, MUHASEBE).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.advance").value(true));
        scan();
        assertThat(finding("KR-07", "PAYMENT", payment)).containsEntry("status", "RESOLVED");
        // Kendiliğinden kapanan bulgu, durum geri gelince yeniden açılır
        call("PUT", "/api/v1/payments/" + payment + "/advance?value=false", null, MUHASEBE).andExpect(status().isOk());
        scan();
        assertThat(finding("KR-07", "PAYMENT", payment)).containsEntry("status", "OPEN");
    }

    @Test
    void olu_stokta_yanlis_alarm_gerekce_ve_ikinci_kisi_ister_tutar_degismedikce_acilmaz() throws Exception {
        opening("100", "600", TODAY.minusDays(200));
        scan();
        Map<String, Object> f = finding("KR-08", "PRODUCT", product);
        assertThat(amount(f)).isEqualTo("60000.00");
        String url = "/api/v1/radar/findings/" + f.get("id");

        call("POST", url + "/false-alarm", Map.of("reason", ""), MUHASEBE).andExpect(status().isBadRequest());
        call("POST", url + "/false-alarm", Map.of("reason", "Sezonluk ürün"), MUHASEBE).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_REVIEW"));
        call("POST", url + "/false-alarm/decision?approved=true", null, MUHASEBE).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.message", containsString("farklı biri")));
        call("POST", url + "/false-alarm/decision?approved=true", null, YONETICI).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FALSE_ALARM"));
        scan();
        assertThat(finding("KR-08", "PRODUCT", product)).containsEntry("status", "FALSE_ALARM");
        call("GET", "/api/v1/radar/summary", null, MUHASEBE).andExpect(jsonPath("$.data.falseAlarmPercent").isNumber());

        opening("1", "600", TODAY.minusDays(190));
        scan();
        assertThat(finding("KR-08", "PRODUCT", product)).containsEntry("status", "OPEN");
        call("GET", "/api/v1/radar/findings", null, SATIS).andExpect(status().isForbidden());
        call("GET", "/api/v1/radar/findings", null, DEPO).andExpect(status().isForbidden());
    }

    @Test
    void suresi_dolan_gelen_fatura_son_iki_gunde_bulunur() throws Exception {
        long doc = receive("SUR2027000000001", "1", "100");
        long later = receive("SUR2027000000777", "1", "200");
        jdbc.update("update inbox_document set response_deadline = ? where id = ?", TODAY.plusDays(2), doc);
        jdbc.update("update inbox_document set response_deadline = ? where id = ?", TODAY.plusDays(3), later);
        scan();
        assertThat(finding("KR-10", "INBOX", doc)).satisfies(f -> assertThat(f.get("due_date").toString()).isEqualTo(TODAY.plusDays(2).toString()));
        assertThat(finding("KR-10", "INBOX", later)).isNull();
    }

    @Test
    void belge_onayi_tarama_ister_basarisiz_tarama_kaydedilir() throws Exception {
        runner.runIfRequested();
        long before = jdbc.queryForObject("select count(*) from radar_scan", Long.class);
        runner.runIfRequested();
        assertThat(jdbc.queryForObject("select count(*) from radar_scan", Long.class)).isEqualTo(before);
        opening("5", "50", TODAY.minusDays(10));
        despatch(TODAY.minusDays(1), "SALE");
        runner.runIfRequested();
        assertThat(jdbc.queryForObject("select trigger_type from radar_scan order by id desc limit 1", String.class)).isEqualTo("DOCUMENT");

        // Geçersiz parametre taramayı düşürür: hata kaydı kalır, bulgular değişmez
        Long bad = jdbc.queryForObject("insert into app_parameter_history (parameter_key, value, valid_from) "
                + "values ('radar.deadStockDays', 'bozuk', current_date) returning id", Long.class);
        try {
            assertThat(runner.run(RadarScanService.Trigger.NIGHTLY)).isFalse();
            assertThat(jdbc.queryForObject("select status from radar_scan order by id desc limit 1", String.class)).isEqualTo("FAILED");
        } finally {
            jdbc.update("delete from app_parameter_history where id = ?", bad);
        }
    }
}
