package com.sau.erp.transfer;

import com.fasterxml.jackson.databind.JsonNode;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.sau.erp.radar.RadarRunner;
import com.sau.erp.radar.RadarScanService;
import com.sau.erp.support.IntegrationTestBase;
import com.sau.erp.transfer.service.TransferProposalService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Gün sonu satışından şubeler arası transfere (SUB-02, SKT-03, TRF-01..03, AKS-02, AKS-03, BR-31, BR-33). */
class TransferIntegrationTest extends IntegrationTestBase {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Istanbul"));
    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final RequestPostProcessor DEPO = user("trf-depo", "DEPO");
    private static final RequestPostProcessor YONETICI = user("trf-yonetici", "YONETICI");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransferProposalService proposals;
    @Autowired
    private RadarRunner radar;

    private String code;
    private long central;
    private long a;
    private long b;
    private long yogurt;
    private RequestPostProcessor bolge;
    private RequestPostProcessor subeA;

    @BeforeEach
    void setUp() throws Exception {
        code = "TR" + SEQ.incrementAndGet();
        long region = id(call(post("/api/v1/regions"), YONETICI, Map.of("code", code + "-R", "name", "Bölge " + code)));
        central = id(call(post("/api/v1/warehouses"), DEPO, Map.of("code", code + "-M", "name", "Merkez")));
        a = branch("A", region);
        b = branch("B", region);
        Map<String, Object> p = new HashMap<>(Map.of("code", code + "-Y", "name", "Yoğurt", "productType", "GOODS",
                "unitId", jdbc.queryForObject("select id from unit where code = 'ADET'", Integer.class),
                "vatRateId", jdbc.queryForObject("select id from vat_rate where rate = 10", Integer.class)));
        p.put("expiryKind", "STT");
        yogurt = id(call(post("/api/v1/products"), DEPO, p));
        bolge = user("trf-bolge-" + code, "BOLGE_MUDURU");
        assign(bolge, Map.of("regionId", region));
        subeA = user("trf-sube-" + code, "DEPO");
        assign(subeA, Map.of("warehouseId", a));
    }

    private long branch(String suffix, long region) throws Exception {
        return id(call(post("/api/v1/warehouses"), DEPO, Map.of("code", code + "-" + suffix, "name", suffix + " şubesi",
                "kind", "BRANCH", "regionId", region)));
    }

    private void assign(RequestPostProcessor who, Map<String, Object> scope) throws Exception {
        long userId = id(mvc.perform(get("/api/v1/me").with(who)));
        call(put("/api/v1/regions/users/" + userId), YONETICI, scope).andExpect(status().isOk());
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder r,
                               RequestPostProcessor who, Object body) throws Exception {
        return mvc.perform(r.with(who).contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private JsonNode data(ResultActions r) throws Exception {
        String body = r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(r.andReturn().getResponse().getStatus()).as(body).isLessThan(300);
        return json.readTree(body).get("data");
    }

    private long id(ResultActions r) throws Exception {
        return data(r).get("id").asLong();
    }

    private void opening(long warehouse, int quantity, int daysAgo) throws Exception {
        data(call(post("/api/v1/stock/movements"), DEPO, Map.of("productId", yogurt, "warehouseId", warehouse,
                "movementType", "OPENING", "movementDate", TODAY.minusDays(daysAgo).toString(), "quantity", quantity,
                "unitCost", 150, "description", "açılış", "lotNo", "P1", "expiryDate", TODAY.plusDays(9).toString())));
    }

    private String csv(String... rows) {
        return "sube_kodu;tarih;urun_kodu;miktar;tutar\n" + String.join("\n", rows) + "\n";
    }

    private String row(String branch, int daysAgo, int quantity) {
        LocalDate d = TODAY.minusDays(daysAgo);
        return code + "-" + branch + ";" + d + ";" + code + "-Y;" + quantity + ";" + quantity * 200 + ",00";
    }

    private ResultActions upload(RequestPostProcessor who, String content) throws Exception {
        return mvc.perform(multipart("/api/v1/branch-sales").file(new MockMultipartFile("file", "gun-sonu.csv", "text/csv",
                content.getBytes(StandardCharsets.UTF_8))).with(who));
    }

    /** İş analizi örneği: A'da 120 koli ve günde 5 satış, B'de 20 koli ve günde 10 satış, tarihe 9 gün. */
    private JsonNode example() throws Exception {
        opening(a, 130, 5);
        opening(b, 40, 5);
        data(upload(DEPO, csv(row("A", 2, 4), row("A", 1, 6), row("B", 2, 9), row("B", 1, 11))));
        for (JsonNode t : data(mvc.perform(get("/api/v1/transfers").param("status", "PROPOSED").with(bolge)))) {
            return t;
        }
        throw new AssertionError("öneri açılmadı");
    }

    private BigDecimal stock(long warehouse) {
        return jdbc.queryForObject("select coalesce(sum(quantity), 0) from stock_movement where product_id = ? and warehouse_id = ?",
                BigDecimal.class, yogurt, warehouse);
    }

    @Test
    void sirket_unvani_degisse_de_sevk_edilmis_transferin_irsaliyesi_ayni_kalir() throws Exception {
        long id = example().get("id").asLong();
        step(id, "approve", bolge, Map.of()).andExpect(status().isOk());
        data(step(id, "ship", subeA, Map.of()));
        String before = despatchNote(id);
        JsonNode company = data(mvc.perform(get("/api/v1/definitions/company").with(YONETICI)));
        assertThat(before).contains(company.get("title").asText());
        try {
            renameCompany(company, "Yeni Unvanlı Market A.Ş.");
            assertThat(despatchNote(id)).isEqualTo(before);
        } finally {
            renameCompany(data(mvc.perform(get("/api/v1/definitions/company").with(YONETICI))), company.get("title").asText());
        }
    }

    private void renameCompany(JsonNode company, String title) throws Exception {
        data(call(put("/api/v1/definitions/company"), YONETICI,
                ((com.fasterxml.jackson.databind.node.ObjectNode) company.deepCopy()).put("title", title)));
    }

    private String despatchNote(long id) throws Exception {
        byte[] pdf = mvc.perform(get("/api/v1/transfers/" + id + "/pdf").with(DEPO)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        return new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);
    }

    private ResultActions step(long transfer, String action, RequestPostProcessor who, Object body) throws Exception {
        return call(post("/api/v1/transfers/" + transfer + "/" + action), who, body);
    }

    private Map<String, Object> received(JsonNode transfer, int quantity) {
        return Map.of("lines", List.of(Map.of("lineId", transfer.get("lines").get(0).get("id").asLong(), "quantity", quantity)));
    }

    @Test
    void ayni_dosya_ve_ayni_gun_ikinci_kez_islenmez() throws Exception {
        opening(a, 100, 5);
        String content = csv(row("A", 1, 10));
        upload(DEPO, content).andExpect(status().isCreated()).andExpect(jsonPath("$.data.amountTry").value(2000.0));
        assertThat(stock(a)).isEqualByComparingTo("90");
        upload(DEPO, content).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.message", containsString("SUB-02")));
        upload(DEPO, csv(row("A", 1, 11))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message", containsString("daha önce alındı")));
        assertThat(stock(a)).isEqualByComparingTo("90");
    }

    @Test
    void hatali_satir_dosyanin_tamamini_durdurur() throws Exception {
        opening(a, 10, 5);
        upload(DEPO, csv(row("A", 2, 5), row("A", 1, 6))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("satir 3"))
                .andExpect(jsonPath("$.error.details[0].message", containsString("BR-14")));
        upload(DEPO, csv(row("A", 2, 5), row("YOK", 1, 6))).andExpect(status().isBadRequest());
        upload(DEPO, csv(row("A", -1, 5))).andExpect(status().isBadRequest());
        upload(subeA, csv(row("B", 1, 1))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message", containsString("yetki alanınızda değil")));
        assertThat(stock(a)).isEqualByComparingTo("10");
        assertThat(jdbc.queryForObject("select count(*) from branch_sale where warehouse_id = ?", Integer.class, a)).isZero();
    }

    @Test
    void yogurt_ornegi_70_koli_onerilir_onaysiz_stok_degismez() throws Exception {
        JsonNode t = example();
        JsonNode c = t.get("calculation");
        assertThat(t.get("lines").get(0).get("quantity").decimalValue()).isEqualByComparingTo("70");
        assertThat(c.get("daysLeft").asInt()).isEqualTo(9);
        assertThat(c.get("wasteBefore").decimalValue()).isEqualByComparingTo("75");
        assertThat(c.get("wasteAfter").decimalValue()).isEqualByComparingTo("5");
        assertThat(c.get("savedTry").decimalValue()).isEqualByComparingTo("10500");
        assertThat(stock(a)).isEqualByComparingTo("120");
        assertThat(stock(b)).isEqualByComparingTo("20");
        // Aynı veriyle yenilemek ikinci öneri açmaz
        proposals.refresh(TODAY);
        assertThat(jdbc.queryForObject("select count(*) from branch_transfer where from_warehouse_id = ?", Integer.class, a)).isEqualTo(1);
        // Onaysız sevk edilemez
        step(t.get("id").asLong(), "ship", DEPO, Map.of()).andExpect(status().isUnprocessableEntity());
        // Radar: 75 koli, 150 TL maliyetle 11.250 TL
        assertThat(radar.run(RadarScanService.Trigger.MANUAL)).isTrue();
        Map<String, Object> f = jdbc.queryForMap("select amount_try, detail from radar_finding where finding_key like ? "
                + "and status = 'OPEN'", "KR-11:%:" + a);
        assertThat((BigDecimal) f.get("amount_try")).isEqualByComparingTo("11250");
        assertThat((String) f.get("detail")).contains("75 elde kalır");
        // Bölge müdürünün masasında durur
        mvc.perform(get("/api/v1/work-items").with(bolge)).andExpect(jsonPath("$.data[*].link",
                hasItem("/stok/transferler/" + t.get("id").asLong())))
                // Son tarih bölge müdürünün 24 saatlik yanıt süresidir; yasal süre sayılmaz, sırayı değiştirmez
                .andExpect(jsonPath("$.data[?(@.link == '/stok/transferler/" + t.get("id").asLong() + "')].dueDate",
                        hasItem(LocalDate.now(ZoneId.of("Europe/Istanbul")).plusDays(1).toString())))
                .andExpect(jsonPath("$.data[?(@.link == '/stok/transferler/" + t.get("id").asLong() + "')].legalDeadline").isEmpty());
    }

    @Test
    void onay_sevk_ve_teslimle_stok_iki_subede_guncellenir() throws Exception {
        long id = example().get("id").asLong();
        step(id, "approve", DEPO, Map.of()).andExpect(status().isForbidden());
        step(id, "approve", user("trf-baska-bolge", "BOLGE_MUDURU"), Map.of()).andExpect(status().isForbidden());
        step(id, "approve", bolge, Map.of()).andExpect(status().isOk());
        step(id, "approve", bolge, Map.of()).andExpect(status().isUnprocessableEntity());
        assertThat(stock(a)).isEqualByComparingTo("120");

        mvc.perform(get("/api/v1/transfers/" + id + "/pdf").with(DEPO)).andExpect(status().isUnprocessableEntity());
        JsonNode shipped = data(step(id, "ship", subeA, Map.of("vehiclePlate", "54 AB 123")));
        assertThat(shipped.get("transferNo").asText()).startsWith("SVK");
        // Yoldaki mal iki şubede de yok
        assertThat(stock(a)).isEqualByComparingTo("50");
        assertThat(stock(b)).isEqualByComparingTo("20");
        byte[] pdf = mvc.perform(get("/api/v1/transfers/" + id + "/pdf").with(DEPO)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");

        step(id, "receive", subeA, received(shipped, 70)).andExpect(status().isForbidden());
        JsonNode done = data(step(id, "receive", DEPO, received(shipped, 70)));
        assertThat(done.get("status").asText()).isEqualTo("RECEIVED");
        assertThat(stock(b)).isEqualByComparingTo("90");
        // Kim, hangi adımı yaptı (AKS-03)
        assertThat(done.get("steps").findValuesAsText("name")).containsExactly("Bölge müdürü onayı", "Sevk irsaliyesi ve çıkış",
                "Teslim alma ve sayım");
        assertThat(done.get("steps").findValuesAsText("result")).containsExactly("ONAY", "SEVK", "TESLIM");
        assertThat(jdbc.queryForObject("select count(*) from process_instances where id = (select process_instance_id "
                + "from branch_transfer where id = ?)", Integer.class, id)).isZero();
    }

    @Test
    void eksik_teslim_aciklanana_kadar_acik_kalir_sonra_fire_yazilir() throws Exception {
        long id = example().get("id").asLong();
        step(id, "approve", bolge, Map.of()).andExpect(status().isOk());
        JsonNode shipped = data(step(id, "ship", subeA, Map.of()));
        step(id, "receive", DEPO, received(shipped, 71)).andExpect(status().isBadRequest());
        JsonNode t = data(step(id, "receive", DEPO, received(shipped, 67)));
        assertThat(t.get("openDifference").asBoolean()).isTrue();
        assertThat(stock(b)).isEqualByComparingTo("87");
        mvc.perform(get("/api/v1/work-items").with(bolge))
                .andExpect(jsonPath("$.data[*].title", hasItem("Eksik teslim açıklama bekliyor")));

        Map<String, Object> reason = Map.of("lineId", t.get("lines").get(0).get("id").asLong(), "kind", "WASTE", "note", "Koli ezildi");
        step(id, "differences", DEPO, reason).andExpect(status().isForbidden());
        t = data(step(id, "differences", bolge, reason));
        assertThat(t.get("openDifference").asBoolean()).isFalse();
        step(id, "differences", bolge, reason).andExpect(status().isUnprocessableEntity());
        // Fire gönderenin hareketlerinde görünür, şirket toplamı 3 azalır
        assertThat(stock(a)).isEqualByComparingTo("50");
        assertThat(jdbc.queryForObject("select sum(quantity) from stock_movement where product_id = ? and movement_type = 'WASTE'",
                BigDecimal.class, yogurt)).isEqualByComparingTo("-3");
        assertThat(jdbc.queryForObject("select unit_cost from stock_movement where product_id = ? and movement_type = 'WASTE'",
                BigDecimal.class, yogurt)).isEqualByComparingTo("150");
        assertThat(t.get("steps").findValuesAsText("name")).contains("Eksik teslimin açıklanması");
    }

    @Test
    void yanitlanmayan_oneri_yoneticiye_gecer() throws Exception {
        long id = example().get("id").asLong();
        assertThat(jdbc.queryForObject("select escalated_at is null from branch_transfer where id = ?", Boolean.class, id)).isTrue();
        proposals.escalateOverdue(Instant.now().plus(23, ChronoUnit.HOURS));
        step(id, "reject", user("trf-kimse", "MUHASEBE"), Map.of("reason", "x")).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("select escalated_at is null from branch_transfer where id = ?", Boolean.class, id)).isTrue();
        proposals.escalateOverdue(Instant.now().plus(25, ChronoUnit.HOURS));
        step(id, "approve", bolge, Map.of()).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.message", containsString("AKS-02")));
        mvc.perform(get("/api/v1/work-items").with(YONETICI)).andExpect(jsonPath("$.data[*].link", hasItem("/stok/transferler/" + id)));
        JsonNode t = data(step(id, "approve", YONETICI, Map.of()));
        assertThat(t.get("steps").findValuesAsText("name")).containsExactly("Bölge müdürü onayı", "Yönetici onayı",
                "Sevk irsaliyesi ve çıkış");
        assertThat(t.get("steps").get(0).get("result").asText()).isEqualTo("SURE_DOLDU");
    }

    @Test
    void reddedilen_oneri_yeniden_acilmaz_gecersizlesen_geri_cekilir() throws Exception {
        long id = example().get("id").asLong();
        step(id, "reject", bolge, Map.of("reason", " ")).andExpect(status().isBadRequest());
        step(id, "reject", bolge, Map.of("reason", "B şubesinde soğutucu arızalı")).andExpect(status().isOk());
        proposals.refresh(TODAY);
        assertThat(jdbc.queryForObject("select count(*) from branch_transfer where from_warehouse_id = ?", Integer.class, a)).isEqualTo(1);

        jdbc.update("delete from branch_transfer_line where transfer_id = ?", id);
        jdbc.update("delete from branch_transfer where id = ?", id);
        proposals.refresh(TODAY);
        long second = jdbc.queryForObject("select id from branch_transfer where from_warehouse_id = ?", Long.class, a);
        // A şubesi bugün çok sattı: elde kalacak mal yok
        data(upload(DEPO, csv(row("A", 0, 115))));
        assertThat(jdbc.queryForObject("select status from branch_transfer where id = ?", String.class, second)).isEqualTo("CANCELLED");
    }

    @Test
    void stogu_olmayan_gun_satis_hizini_dusurmez() throws Exception {
        opening(a, 130, 3);
        opening(b, 40, 2);
        // B'nin rafı 3 gün önce boştu: hızı (0+10+10)/3 değil 10 olmalı
        jdbc.update("insert into product (code, name, product_type, unit_id, vat_rate_id) select ?, 'Ekmek', product_type, unit_id, "
                + "vat_rate_id from product where id = ?", code + "-E", yogurt);
        long ekmek = jdbc.queryForObject("select id from product where code = ?", Long.class, code + "-E");
        data(call(post("/api/v1/stock/movements"), DEPO, Map.of("productId", ekmek, "warehouseId", b, "movementType", "OPENING",
                "movementDate", TODAY.minusDays(5).toString(), "quantity", 10, "unitCost", 5, "description", "açılış")));
        data(upload(DEPO, csv(row("A", 2, 5), row("A", 1, 5), row("B", 3, 1).replace("-Y;", "-E;"), row("B", 2, 10), row("B", 1, 10))));
        JsonNode t = data(mvc.perform(get("/api/v1/transfers").param("status", "PROPOSED").with(bolge))).get(0);
        assertThat(t.get("calculation").get("toDailySales").decimalValue()).isEqualByComparingTo("10");
    }

    @Test
    void merkezden_dagitim_onaysiz_baslar_irsaliyesiz_cikis_yapilamaz() throws Exception {
        opening(central, 200, 1);
        Map<String, Object> line = Map.of("productId", yogurt, "quantity", 60);
        call(post("/api/v1/stock/transfers"), DEPO, Map.of("fromWarehouseId", central, "toWarehouseId", a,
                "movementDate", TODAY.toString(), "lines", List.of(line))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("TRF-03")));
        Map<String, Object> body = Map.of("fromWarehouseId", central, "toWarehouseId", a, "lines", List.of(line));
        call(post("/api/v1/transfers"), subeA, body).andExpect(status().isForbidden());
        call(post("/api/v1/transfers"), DEPO, Map.of("fromWarehouseId", a, "toWarehouseId", b, "lines", List.of(line)))
                .andExpect(status().isBadRequest());
        JsonNode t = data(call(post("/api/v1/transfers"), DEPO, body));
        assertThat(t.get("status").asText()).isEqualTo("APPROVED");
        assertThat(t.get("steps").get(0).get("nodeId").asText()).isEqualTo("sevk");
        t = data(step(t.get("id").asLong(), "ship", DEPO, Map.of()));
        assertThat(t.get("lines").get(0).get("lotNo").asText()).isEqualTo("P1");
        data(step(t.get("id").asLong(), "receive", subeA, received(t, 60)));
        assertThat(stock(central)).isEqualByComparingTo("140");
        assertThat(stock(a)).isEqualByComparingTo("60");

        JsonNode second = data(call(post("/api/v1/transfers"), DEPO, body));
        data(step(second.get("id").asLong(), "cancel", DEPO, Map.of("reason", "Araç yok")));
        assertThat(stock(central)).isEqualByComparingTo("140");
    }
}
