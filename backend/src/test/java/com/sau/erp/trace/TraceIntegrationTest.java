package com.sau.erp.trace;

import com.jayway.jsonpath.JsonPath;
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

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** "Neden bu rakam?" izi: hareketlerin toplamı ekrandaki rakama eşittir (IZ-01), belge yetkiye göre görünür (IZ-02). */
class TraceIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("iz-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor YONETICI = user("iz-yonetici", "YONETICI");
    private static final RequestPostProcessor SATIS = user("iz-satis", "SATIS");
    private static final RequestPostProcessor DEPO = user("iz-depo", "DEPO");
    private static final RequestPostProcessor SUBE = user("iz-sube", "DEPO");
    /** Faturalar kendi yılında kesilir (BR-04 diğer testleri etkilemesin). */
    private static final String YEAR = "from=2097-01-01&to=2097-12-31";
    private static final String[] VKN = {"7333450018", "7333450026", "7333450034", "7333450041", "7333450059", "7333450067", "7333450075", "7333450083"};
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    private JdbcTemplate jdbc;

    private int n;
    private long party;
    private long warehouse;
    private long product;
    private long unit;

    @BeforeEach
    void setUp() throws Exception {
        n = SEQ.incrementAndGet();
        unit = jdbc.queryForObject("select id from unit where code = 'ADET'", Long.class);
        long vat = jdbc.queryForObject("select id from vat_rate where name = 'KDV %20'", Long.class);
        party = id(call("POST", "/api/v1/parties", Map.of("code", "IZ-C" + n, "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                "title", "İz Ticaret " + n, "taxId", VKN[n - 1], "taxOffice", "Sakarya"), MUHASEBE));
        warehouse = id(call("POST", "/api/v1/warehouses", Map.of("code", "IZ-W" + n, "name", "İz depo " + n), DEPO));
        product = id(call("POST", "/api/v1/products", Map.of("code", "IZ-P" + n, "name", "İz ürün " + n, "productType", "GOODS",
                "unitId", unit, "vatRateId", vat, "salesPrice", 200), DEPO));
    }

    // ------------------------------------------------------------------ yardımcılar

    private ResultActions call(String method, String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private static long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
                "$.data.id")).longValue();
    }

    private ResultActions trace(String url, RequestPostProcessor as) throws Exception {
        return call("GET", "/api/v1/trace/" + url, null, as);
    }

    private BigDecimal number(ResultActions r, String path) throws Exception {
        return new BigDecimal(JsonPath.read(r.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), path).toString());
    }

    private void opening(String quantity, String cost) throws Exception {
        id(call("POST", "/api/v1/stock/movements", Map.of("productId", product, "warehouseId", warehouse, "movementType", "OPENING",
                "movementDate", "2026-01-05", "quantity", quantity, "unitCost", cost, "description", "Açılış"), DEPO));
    }

    private long sale(String quantity, String price) throws Exception {
        long inv = id(call("POST", "/api/v1/invoices", Map.of("partyId", party, "issueDate", "2097-03-01", "warehouseId", warehouse,
                "lines", List.of(Map.of("productId", product, "quantity", quantity, "unitPrice", price))), SATIS));
        call("POST", "/api/v1/invoices/" + inv + "/approve", null, YONETICI).andExpect(status().isOk());
        return inv;
    }

    // ------------------------------------------------------------------ testler

    @Test
    void cari_bakiye_hareketlerin_toplamina_esittir_ve_belgesi_gorunur() throws Exception {
        opening("10", "50");
        long invoice = sale("2", "100.55");
        long cancelled = sale("1", "80");
        call("POST", "/api/v1/invoices/" + cancelled + "/cancel", null, YONETICI).andExpect(status().isOk());

        BigDecimal onScreen = number(call("GET", "/api/v1/parties/" + party, null, MUHASEBE), "$.data.balance.balance");
        assertThat(onScreen).isEqualByComparingTo("241.32");
        ResultActions trace = trace("parties/" + party + "/balance", MUHASEBE)
                .andExpect(jsonPath("$.data.matches").value(true))
                .andExpect(jsonPath("$.data.lines", hasSize(3)))
                .andExpect(jsonPath("$.data.lines[?(@.type == 'REVERSAL')]", hasSize(1)))
                .andExpect(jsonPath("$.data.lines[?(@.document.id == " + invoice + ")].document.type").value("INVOICE"))
                .andExpect(jsonPath("$.data.lines[2].document.approvedBy").isNotEmpty())
                .andExpect(jsonPath("$.data.lines[2].document.approvedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.lines[2].recordedAt").isNotEmpty());
        assertThat(number(trace, "$.data.displayed")).isEqualByComparingTo(onScreen);
        assertThat(number(trace, "$.data.lines[2].running")).isEqualByComparingTo(onScreen);
    }

    @Test
    void cok_hareketli_caride_eskiler_tek_satirda_toplanir_ve_toplam_yine_tutar() throws Exception {
        jdbc.update("insert into party_transaction (party_id, txn_date, source_type, description, debit, debit_try, currency_code) "
                + "select ?, date '2026-01-01' + (g % 40), 'ADJUSTMENT', 'Toplu', g * 0.01, g * 0.01, 'TRY' "
                + "from generate_series(1, 620) g", party);

        ResultActions trace = trace("parties/" + party + "/balance", MUHASEBE)
                .andExpect(jsonPath("$.data.matches").value(true))
                .andExpect(jsonPath("$.data.lines", hasSize(TraceService.MAX_LINES)))
                .andExpect(jsonPath("$.data.earlierCount").value(120));
        assertThat(number(trace, "$.data.total")).isEqualByComparingTo("1925.10");
    }

    @Test
    void stok_izinde_faturayi_acamayan_rol_belgeyi_goremez() throws Exception {
        opening("10", "50");
        long invoice = sale("3", "100");
        String url = "products/" + product + "/stock?warehouseId=" + warehouse;

        ResultActions sales = trace(url, SATIS).andExpect(jsonPath("$.data.matches").value(true))
                .andExpect(jsonPath("$.data.lines[1].document.id").value(invoice))
                .andExpect(jsonPath("$.data.lines[0].document").doesNotExist());
        assertThat(number(sales, "$.data.displayed")).isEqualByComparingTo("7");

        trace(url, DEPO).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.matches").value(true))
                .andExpect(jsonPath("$.data.lines[1].document.restricted").value(true))
                .andExpect(jsonPath("$.data.lines[1].document.id").doesNotExist())
                .andExpect(jsonPath("$.data.lines[1].document.number").doesNotExist())
                .andExpect(jsonPath("$.data.lines[1].document.approvedBy").doesNotExist());
    }

    @Test
    void sube_calisani_yalnizca_kendi_deposunun_hareketlerini_toplar() throws Exception {
        opening("10", "50");
        long branch = id(call("POST", "/api/v1/warehouses", Map.of("code", "IZ-S" + n, "name", "İz şube " + n), DEPO));
        id(call("POST", "/api/v1/stock/movements", Map.of("productId", product, "warehouseId", branch, "movementType", "OPENING",
                "movementDate", "2026-01-05", "quantity", 4, "unitCost", 50, "description", "Açılış"), DEPO));
        call("GET", "/api/v1/me", null, SUBE).andExpect(status().isOk()); // kullanıcı kaydı oluşsun
        jdbc.update("update app_user set warehouse_id = ? where username = 'iz-sube'", branch);

        ResultActions own = trace("products/" + product + "/stock", SUBE)
                .andExpect(jsonPath("$.data.matches").value(true)).andExpect(jsonPath("$.data.lines", hasSize(1)));
        assertThat(number(own, "$.data.displayed")).isEqualByComparingTo("4");
        trace("products/" + product + "/stock?warehouseId=" + warehouse, SUBE).andExpect(status().isForbidden());
        jdbc.update("update app_user set warehouse_id = null where username = 'iz-sube'");
    }

    @Test
    void ortalama_maliyet_adim_adim_gorunur() throws Exception {
        opening("10", "100");
        opening("10", "120");
        sale("5", "200");

        ResultActions trace = trace("products/" + product + "/cost", MUHASEBE)
                .andExpect(jsonPath("$.data.lines", hasSize(3)))
                .andExpect(jsonPath("$.data.lines[0].running").value(100.0))
                .andExpect(jsonPath("$.data.lines[1].running").value(110.0))
                .andExpect(jsonPath("$.data.lines[2].detail.quantity").value(15.0))
                .andExpect(jsonPath("$.data.lines[2].detail.unitCost").value(110.0));
        assertThat(number(trace, "$.data.displayed")).isEqualByComparingTo("110");
    }

    @Test
    void kar_satirlarin_toplamina_kurusu_kurusuna_esittir() throws Exception {
        opening("3", "10");
        opening("4", "11.37");
        long first = sale("1", "19.99");
        sale("2", "17.33");
        sale("3", "9.01");
        long line = jdbc.queryForObject("select id from invoice_line where invoice_id = ?", Long.class, first);
        long ret = id(call("POST", "/api/v1/invoices/" + first + "/returns", Map.of("issueDate", "2097-03-02",
                "lines", List.of(Map.of("originalLineId", line, "quantity", 1))), SATIS));
        call("POST", "/api/v1/invoices/" + ret + "/approve", null, YONETICI).andExpect(status().isOk());

        String report = call("GET", "/api/v1/reports/margins?groupBy=product&" + YEAR, null, YONETICI)
                .andReturn().getResponse().getContentAsString();
        BigDecimal onScreen = new BigDecimal(JsonPath.<List<Object>>read(report,
                "$.data[?(@.id == " + product + ")].profit").get(0).toString());
        for (String group : List.of("product/" + product, "party/" + party)) {
            ResultActions trace = trace("margins/" + group + "?" + YEAR, YONETICI)
                    .andExpect(jsonPath("$.data.matches").value(true))
                    .andExpect(jsonPath("$.data.lines", hasSize(4)))
                    .andExpect(jsonPath("$.data.lines[3].type").value("SALES_RETURN"));
            assertThat(number(trace, "$.data.total")).isEqualByComparingTo(onScreen);
        }
    }

    @Test
    void iz_rakamin_gorundugu_ekranla_ayni_rollere_aciktir() throws Exception {
        trace("parties/" + party + "/balance", DEPO).andExpect(status().isForbidden());
        trace("products/" + product + "/cost", SATIS).andExpect(status().isForbidden());
        trace("margins/product/" + product + "?" + YEAR, DEPO).andExpect(status().isForbidden());
        jdbc.update("update party set party_role = 'SUPPLIER' where id = ?", party);
        trace("parties/" + party + "/balance", SATIS).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.message", containsString("müşteri")));
        trace("margins/product/" + product + "?" + YEAR, YONETICI).andExpect(status().isNotFound());
    }
}
