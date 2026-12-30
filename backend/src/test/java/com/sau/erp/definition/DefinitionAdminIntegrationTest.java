package com.sau.erp.definition;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tanımlar ekranı (TAN-01, TAN-02, TAN-03). Şirket bilgisi bütün testlerin ortak kaydıdır: her testten sonra eski haline
 * döner. Fatura yılları 2116 ve 2117.
 */
class DefinitionAdminIntegrationTest extends IntegrationTestBase {

    private static final String COMPANY = "/api/v1/definitions/company";
    private static final String UNITS = "/api/v1/definitions/units";
    private static final String VATS = "/api/v1/definitions/vat-rates";
    private static final RequestPostProcessor YONETICI = user("tan-yonetici", "YONETICI");
    private static final RequestPostProcessor MUHASEBE = user("tan-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor SATIS = user("tan-satis", "SATIS");

    @Autowired
    private JdbcTemplate jdbc;

    private ObjectNode original;

    @BeforeEach
    void setUp() throws Exception {
        original = (ObjectNode) data(send("GET", COMPANY, null, SATIS));
    }

    @AfterEach
    void sirketi_eski_haline_dondur() throws Exception {
        ObjectNode back = original.deepCopy();
        back.set("id", data(send("GET", COMPANY, null, SATIS)).get("id"));
        send("PUT", COMPANY, back, YONETICI).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ yardımcılar

    private ResultActions send(String method, String url, Object body, RequestPostProcessor as) throws Exception {
        var r = request(HttpMethod.valueOf(method), url).with(as);
        if (body != null) {
            r.contentType(MediaType.APPLICATION_JSON).content(toJson(body));
        }
        return mvc.perform(r);
    }

    private JsonNode data(ResultActions r) throws Exception {
        String body = r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(r.andReturn().getResponse().getStatus()).as(body).isLessThan(300);
        return json.readTree(body).get("data");
    }

    private JsonNode unit(String code, String name, String ubl) throws Exception {
        return data(send("POST", UNITS, Map.of("code", code, "name", name, "ublCode", ubl), YONETICI));
    }

    private JsonNode vat(String rate) throws Exception {
        return data(send("POST", VATS, Map.of("rate", rate, "name", "KDV %" + rate), YONETICI));
    }

    private long customer(String code, String vkn) throws Exception {
        return data(send("POST", "/api/v1/parties", Map.of("code", code, "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                "title", code + " Ltd. Şti.", "taxId", vkn, "taxOffice", "Sakarya"), MUHASEBE)).get("id").asLong();
    }

    private long invoice(long party, String date, long unit, Object vatRate) throws Exception {
        return data(draft(party, date, unit, vatRate)).get("id").asLong();
    }

    private ResultActions draft(long party, String date, long unit, Object vatRate) throws Exception {
        return send("POST", "/api/v1/invoices", Map.of("partyId", party, "issueDate", date, "lines", List.of(Map.of(
                "description", "Danışmanlık", "quantity", 2, "unitId", unit, "unitPrice", 100, "vatRate", vatRate))), SATIS);
    }

    private void approve(long invoice) throws Exception {
        data(send("POST", "/api/v1/invoices/" + invoice + "/approve", null, MUHASEBE));
    }

    private String pdf(long invoice) throws Exception {
        byte[] pdf = send("GET", "/api/v1/invoices/" + invoice + "/pdf", null, SATIS).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        return new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);
    }

    private String ubl(long invoice) throws Exception {
        return send("GET", "/api/v1/invoices/" + invoice + "/ubl", null, SATIS).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private List<Integer> together(Callable<ResultActions> first, Callable<ResultActions> second) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (Callable<ResultActions> call : List.of(first, second)) {
                results.add(pool.submit(() -> {
                    start.await();
                    return call.call().andReturn().getResponse().getStatus();
                }));
            }
            for (Future<Integer> r : results) {
                statuses.add(r.get());
            }
        }
        return statuses;
    }

    // ------------------------------------------------------------------ yetki

    @Test
    void tanimlari_yalnizca_yonetici_degistirir() throws Exception {
        long adet = jdbc.queryForObject("select id from unit where code = 'ADET'", Long.class);
        Map<String, Object> unit = Map.of("code", "TANX", "name", "Deneme", "ublCode", "XX");
        for (RequestPostProcessor who : List.of(MUHASEBE, SATIS, user("tan-depo", "DEPO"))) {
            send("PUT", COMPANY, original, who).andExpect(status().isForbidden());
            send("POST", UNITS, unit, who).andExpect(status().isForbidden());
            send("PUT", UNITS + "/" + adet, unit, who).andExpect(status().isForbidden());
            send("POST", UNITS + "/" + adet + "/deactivate", null, who).andExpect(status().isForbidden());
            send("DELETE", UNITS + "/" + adet, null, who).andExpect(status().isForbidden());
            send("GET", UNITS + "/" + adet + "/usage", null, who).andExpect(status().isForbidden());
            send("POST", VATS, Map.of("rate", 33, "name", "x"), who).andExpect(status().isForbidden());
            send("DELETE", VATS + "/1", null, who).andExpect(status().isForbidden());
        }
    }

    // ------------------------------------------------------------------ şirket (TAN-01)

    @Test
    void sirket_ve_birim_adi_degisince_eski_faturanin_pdf_ve_xml_ciktisi_ayni_kalir() throws Exception {
        JsonNode koli = unit("TANKOLI", "Koli", "CT");
        long party = customer("TAN-ESKI", "8361200014");
        long old = invoice(party, "2116-03-01", koli.get("id").asLong(), 20);
        long waiting = invoice(party, "2116-03-02", koli.get("id").asLong(), 20);
        approve(old);
        String oldPdf = pdf(old);
        String oldUbl = ubl(old);
        assertThat(oldPdf).contains(original.get("title").asText()).contains("TANKOLI");
        assertThat(oldUbl).contains(original.get("title").asText()).contains("unitCode=\"CT\"");

        ObjectNode changed = original.deepCopy();
        changed.put("title", "Yeni Unvan Gıda A.Ş.").put("taxId", "8361200030").put("address", "Yeni Adres 5").put("taxOffice", "Adapazarı");
        data(send("PUT", COMPANY, changed, YONETICI));
        data(send("PUT", UNITS + "/" + koli.get("id"), Map.of("code", "TANKOLI", "name", "Büyük koli", "ublCode", "CT",
                "version", koli.get("version").asInt()), YONETICI));

        assertThat(pdf(old)).isEqualTo(oldPdf);
        assertThat(ubl(old)).isEqualTo(oldUbl);

        // Değişiklikten önce taslak olan fatura, onaylandığı andaki bilgiyi taşır
        approve(waiting);
        assertThat(pdf(waiting)).contains("Yeni Unvan Gıda A.Ş.").contains("8361200030").contains("Yeni Adres 5");
        assertThat(ubl(waiting)).contains("Yeni Unvan Gıda A.Ş.").contains("8361200030");
    }

    @Test
    void sirket_bilgisi_denetlenir_degisiklik_denetim_kaydina_yazilir() throws Exception {
        send("PUT", COMPANY, original.deepCopy().put("taxId", "1111111115"), YONETICI).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("taxId"));
        send("PUT", COMPANY, original.deepCopy().put("title", " "), YONETICI).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("title"));
        send("PUT", COMPANY, original.deepCopy().put("mersisNo", "123"), YONETICI).andExpect(status().isBadRequest());

        // Hiçbir alan değişmediyse yeni sürüm açılmaz
        assertThat(data(send("PUT", COMPANY, original, YONETICI)).get("id")).isEqualTo(original.get("id"));

        JsonNode saved = data(send("PUT", COMPANY, original.deepCopy().put("phone", " 0264 111 22 33 "), YONETICI));
        assertThat(saved.get("phone").asText()).isEqualTo("0264 111 22 33");
        Map<String, Object> audit = jdbc.queryForMap("select action, old_value ->> 'phone' as old, new_value ->> 'phone' as new "
                + "from audit_log where entity_type = 'COMPANY' and entity_id = ?", saved.get("id").asLong());
        assertThat(audit.get("action")).isEqualTo("UPDATE");
        assertThat(audit.get("new")).isEqualTo("0264 111 22 33");
        assertThat(audit.get("old")).isEqualTo(original.hasNonNull("phone") ? original.get("phone").asText() : null);
    }

    @Test
    void ayni_anda_iki_sirket_degisikliginden_yalnizca_biri_yazilir() throws Exception {
        List<Integer> statuses = together(
                () -> send("PUT", COMPANY, original.deepCopy().put("title", "Birinci A.Ş."), YONETICI),
                () -> send("PUT", COMPANY, original.deepCopy().put("title", "İkinci A.Ş."), YONETICI));
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);

        send("PUT", COMPANY, original.deepCopy().put("title", "Eski sayfadan A.Ş."), YONETICI).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONCURRENT_UPDATE"));
    }

    // ------------------------------------------------------------------ birim (TAN-02)

    @Test
    void kullanilmamis_birim_degisir_ve_silinir() throws Exception {
        JsonNode u = unit("TANPLT", "Palet", "PF");
        send("POST", UNITS, Map.of("code", "tanplt", "name", "x", "ublCode", "PF"), YONETICI).andExpect(status().isConflict());
        send("POST", UNITS, Map.of("code", "TANY", "name", "x", "ublCode", "<a>"), YONETICI).andExpect(status().isBadRequest());

        String url = UNITS + "/" + u.get("id");
        Map<String, Object> body = Map.of("code", "TANPAL", "name", "Palet", "ublCode", "PX", "version", u.get("version").asInt());
        assertThat(data(send("PUT", url, body, YONETICI)).get("code").asText()).isEqualTo("TANPAL");
        // Aynı sürümle ikinci kayıt: başkasının değişikliği ezilmez
        send("PUT", url, body, YONETICI).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONCURRENT_UPDATE"));

        data(send("GET", url + "/usage", null, YONETICI));
        send("DELETE", url, null, YONETICI).andExpect(status().isOk());
        send("GET", url, null, YONETICI).andExpect(status().isNotFound());
        assertThat(jdbc.queryForList("select action from audit_log where entity_type = 'UNIT' and entity_id = ? order by id",
                String.class, u.get("id").asLong())).containsExactly("CREATE", "UPDATE", "DELETE");
    }

    @Test
    void kullanilmis_birimin_kodu_kilitlidir_silinemez_pasife_alinir() throws Exception {
        JsonNode u = unit("TANPKT", "Paket", "PK");
        long id = u.get("id").asLong();
        long party = customer("TAN-BRM", "8361200022");
        long kdv20 = jdbc.queryForObject("select id from vat_rate where rate = 20", Long.class);
        Map<String, Object> product = new HashMap<>(Map.of("code", "TAN-PKT", "name", "Paketli ürün", "productType", "SERVICE",
                "unitId", id, "vatRateId", kdv20, "salesPrice", 10));
        JsonNode p = data(send("POST", "/api/v1/products", product, YONETICI));
        String url = UNITS + "/" + id;

        JsonNode usage = data(send("GET", url + "/usage", null, YONETICI));
        assertThat(usage.get("used").asBoolean()).isTrue();
        assertThat(usage.get("activeProductCount").asInt()).isEqualTo(1);

        send("PUT", url, Map.of("code", "TANPK2", "name", "Paket", "ublCode", "PK", "version", 0), YONETICI)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.details[0].field").value("code"));
        send("PUT", url, Map.of("code", "TANPKT", "name", "Paket", "ublCode", "CT", "version", 0), YONETICI)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.details[0].field").value("ublCode"));
        send("DELETE", url, null, YONETICI).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("TAN-02")));

        assertThat(data(send("POST", url + "/deactivate", null, YONETICI)).get("active").asBoolean()).isFalse();
        // Pasif birim yeni üründe ve serbest satırda seçilemez
        Map<String, Object> second = new HashMap<>(product);
        second.put("code", "TAN-PKT2");
        send("POST", "/api/v1/products", second, YONETICI).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message").value("Pasif birim seçilemez"));
        draft(party, "2116-04-01", id, 20).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message").value("Pasif birim seçilemez"));
        // O birimi zaten kullanan ürün düzenlenebilir ve faturalanabilir
        product.put("name", "Paketli ürün 2");
        product.put("version", p.get("version").asInt());
        data(send("PUT", "/api/v1/products/" + p.get("id"), product, YONETICI));
        data(send("POST", "/api/v1/invoices", Map.of("partyId", party, "issueDate", "2116-04-02",
                "lines", List.of(Map.of("productId", p.get("id").asLong(), "quantity", 1))), SATIS));
    }

    @Test
    void gelen_faturalarin_dayandigi_c62_birimi_silinemez() throws Exception {
        List<Map<String, Object>> c62 = jdbc.queryForList("select id, code, name, version from unit where ubl_code = 'C62'");
        assertThat(c62).hasSize(1);
        send("PUT", UNITS + "/" + c62.get(0).get("id"), Map.of("code", c62.get(0).get("code"), "name", c62.get(0).get("name"),
                "ublCode", "XX", "version", c62.get(0).get("version")), YONETICI).andExpect(status().is4xxClientError());
        send("DELETE", UNITS + "/" + c62.get(0).get("id"), null, YONETICI).andExpect(status().isUnprocessableEntity());
    }

    // ------------------------------------------------------------------ KDV oranı (TAN-03)

    @Test
    void kullanilmamis_oran_degisir_ve_silinir_gecersiz_oran_kaydedilmez() throws Exception {
        for (Object bad : List.of(-1, 101, "18.555")) {
            send("POST", VATS, Map.of("rate", bad, "name", "Hatalı"), YONETICI).andExpect(status().isBadRequest());
        }
        send("POST", VATS, Map.of("rate", 20, "name", "İkinci yirmi"), YONETICI).andExpect(status().isConflict());

        JsonNode v = vat("7");
        String url = VATS + "/" + v.get("id");
        JsonNode updated = data(send("PUT", url, Map.of("rate", 7.5, "name", "KDV %7,5", "version", 0), YONETICI));
        assertThat(updated.get("rate").asDouble()).isEqualTo(7.5);
        send("DELETE", url, null, YONETICI).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from vat_rate where rate = 7.5", Integer.class)).isZero();
    }

    @Test
    void pasif_orandan_kesilmis_faturanin_iadesi_yapilir_yeni_fatura_kesilmez() throws Exception {
        JsonNode v = vat("18");
        String url = VATS + "/" + v.get("id");
        long adet = jdbc.queryForObject("select id from unit where code = 'ADET'", Long.class);
        long party = customer("TAN-KDV", "8361200030");
        long inv = invoice(party, "2117-05-01", adet, 18);
        assertThat(data(send("GET", url + "/usage", null, YONETICI)).get("draftInvoiceCount").asInt()).isEqualTo(1);
        approve(inv);

        send("PUT", url, Map.of("rate", 19, "name", "KDV %19", "version", 0), YONETICI).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("rate"));
        send("DELETE", url, null, YONETICI).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("TAN-03")));
        data(send("POST", url + "/deactivate", null, YONETICI));

        draft(party, "2117-05-02", adet, 18).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("lines[0].vatRate"));

        JsonNode line = data(send("GET", "/api/v1/invoices/" + inv, null, SATIS)).get("lines").get(0);
        JsonNode ret = data(send("POST", "/api/v1/invoices/" + inv + "/returns", Map.of("issueDate", "2117-05-03",
                "lines", List.of(Map.of("originalLineId", line.get("id").asLong(), "quantity", 1))), SATIS));
        approve(ret.get("id").asLong());
        JsonNode approved = data(send("GET", "/api/v1/invoices/" + ret.get("id"), null, SATIS));
        assertThat(approved.get("vatTotal").asDouble()).isEqualTo(18.0);
        assertThat(pdf(ret.get("id").asLong())).contains("118,00 TL");
    }

    @Test
    void ayni_anda_eklenen_ayni_orandan_yalnizca_biri_yazilir() throws Exception {
        Callable<ResultActions> add = () -> send("POST", VATS, Map.of("rate", 13, "name", "KDV %13"), YONETICI);
        assertThat(together(add, add)).containsExactlyInAnyOrder(201, 409);
        long id = jdbc.queryForObject("select id from vat_rate where rate = 13", Long.class);
        send("DELETE", VATS + "/" + id, null, YONETICI).andExpect(status().isOk());
    }
}
