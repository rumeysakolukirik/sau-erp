package com.sau.erp.report;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Raporlar: satış (cari/ürün/ay), KDV özeti, e-Fatura durumu, pano, CSV ve mali müşavir paketi.
 * Veriler yalnızca bu testin kullandığı 2081 yılındadır; tarih aralıklı raporlar başka testlerden etkilenmez.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReportIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("rp-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor SATIS = user("rp-satis", "SATIS");
    private static final RequestPostProcessor DEPO = user("rp-depo", "DEPO");
    private static final String RANGE = "?from=2081-01-01&to=2081-12-31";

    private String invoiceNo1;

    @BeforeAll
    void data() throws Exception {
        String units = body(mvc.perform(get("/api/v1/definitions/units").with(DEPO)));
        long adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        long customer = id(post("/api/v1/parties", Map.of("code", "RP-M1", "partyRole", "CUSTOMER",
                "legalType", "CORPORATE", "title", "Rapor Müşteri A.Ş.", "taxId", "8050100086"), MUHASEBE));
        long inv1 = id(post("/api/v1/invoices", Map.of("partyId", customer, "issueDate", "2081-01-10",
                "dueDate", "2081-02-10", "lines", List.of(Map.of("description", "Hizmet A", "quantity", 1,
                        "unitId", adet, "unitPrice", 100, "vatRate", 20))), SATIS));
        long inv2 = id(post("/api/v1/invoices", Map.of("partyId", customer, "issueDate", "2081-01-20",
                "dueDate", "2081-02-20", "lines", List.of(Map.of("description", "Hizmet B", "quantity", 2,
                        "unitId", adet, "unitPrice", 50, "vatRate", 10))), SATIS));
        // Taslak kalan fatura raporlara girmez
        id(post("/api/v1/invoices", Map.of("partyId", customer, "issueDate", "2081-03-01", "dueDate", "2081-03-01",
                "lines", List.of(Map.of("description", "Taslak", "quantity", 1, "unitId", adet, "unitPrice", 999,
                        "vatRate", 20))), SATIS));
        invoiceNo1 = JsonPath.read(body(post("/api/v1/invoices/" + inv1 + "/approve", null, MUHASEBE)), "$.data.invoiceNo");
        post("/api/v1/invoices/" + inv2 + "/approve", null, MUHASEBE);
    }

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r), "$.data.id")).longValue();
    }

    @Test
    void satis_raporu_cari_urun_ve_ay_bazinda() throws Exception {
        mvc.perform(get("/api/v1/reports/sales" + RANGE + "&groupBy=party").with(SATIS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].key").value("RP-M1"))
                .andExpect(jsonPath("$.data[0].invoiceCount").value(2))
                .andExpect(jsonPath("$.data[0].netAmount").value(200.0))
                .andExpect(jsonPath("$.data[0].vatAmount").value(30.0))
                .andExpect(jsonPath("$.data[0].totalAmount").value(230.0));
        mvc.perform(get("/api/v1/reports/sales" + RANGE + "&groupBy=product").with(SATIS))
                .andExpect(jsonPath("$.data", hasSize(2)));
        mvc.perform(get("/api/v1/reports/sales" + RANGE + "&groupBy=month").with(SATIS))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].key").value("2081-01"));
        mvc.perform(get("/api/v1/reports/sales?from=2081-12-31&to=2081-01-01").with(SATIS))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/reports/sales" + RANGE).with(DEPO)).andExpect(status().isForbidden());
    }

    @Test
    void kdv_ozeti_oran_bazinda() throws Exception {
        mvc.perform(get("/api/v1/reports/vat" + RANGE).with(MUHASEBE))
                .andExpect(jsonPath("$.data.rates", hasSize(2)))
                .andExpect(jsonPath("$.data.rates[0].rate").value(10.0))
                .andExpect(jsonPath("$.data.rates[0].salesBase").value(100.0))
                .andExpect(jsonPath("$.data.rates[0].salesVat").value(10.0))
                .andExpect(jsonPath("$.data.rates[1].salesVat").value(20.0))
                .andExpect(jsonPath("$.data.salesVat").value(30.0))
                .andExpect(jsonPath("$.data.purchaseVat").value(0.0))
                .andExpect(jsonPath("$.data.netVatPayable").value(30.0));
        mvc.perform(get("/api/v1/reports/vat" + RANGE).with(SATIS)).andExpect(status().isForbidden());
    }

    @Test
    void einvoice_durumu_ve_pano() throws Exception {
        mvc.perform(get("/api/v1/reports/einvoice-status" + RANGE).with(MUHASEBE))
                .andExpect(jsonPath("$.data.counts[?(@.status == 'DRAFT')].count").value(1))
                .andExpect(jsonPath("$.data.attention", hasSize(2)))
                .andExpect(jsonPath("$.data.attention[0].reason", containsString("gönderilmedi")));
        mvc.perform(get("/api/v1/reports/dashboard").with(SATIS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.salesByMonth", hasSize(6)))
                .andExpect(jsonPath("$.data.draftInvoices").isNumber());
    }

    @Test
    void csv_ve_mali_musavir_paketi() throws Exception {
        var csv = mvc.perform(get("/api/v1/reports/sales/export" + RANGE).with(SATIS))
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(header().string("Content-Disposition", containsString("satis-party-2081-01-01")))
                .andReturn().getResponse().getContentAsByteArray();
        String text = new String(csv, StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿Anahtar;");
        assertThat(text).contains("RP-M1;Rapor Müşteri A.Ş.;2;200,00;30,00;0,00;230,00");

        byte[] zip = mvc.perform(get("/api/v1/reports/accountant-export" + RANGE).with(MUHASEBE))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("application/zip")))
                .andReturn().getResponse().getContentAsByteArray();
        Map<String, String> files = new HashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                files.put(e.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        assertThat(files).containsKeys("satis-faturalari.csv", "alis-faturalari.csv", "tahsilat-odeme.csv",
                "kdv-ozeti.csv", "cari-bakiyeler.csv", "OKUBENI.txt");
        assertThat(files.get("satis-faturalari.csv")).contains(invoiceNo1).doesNotContain("Taslak");
        assertThat(files.get("cari-bakiyeler.csv")).contains("RP-M1");
        mvc.perform(get("/api/v1/reports/accountant-export" + RANGE).with(SATIS)).andExpect(status().isForbidden());
    }
}
