package com.sau.erp.common.observability;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.audit.AuditLogRepository;
import com.sau.erp.support.IntegrationTestBase;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Uçtan uca izlenebilirlik: W3C traceparent ile gelen iz sürdürülür, yanıtta X-Trace-Id ve gövdede traceId
 * döner, denetim kaydına aynı iz yazılır; iş metrikleri sayılır. (Boot testlerde tracing'i kapatır;
 * @AutoConfigureObservability ile açılır.)
 */
@AutoConfigureObservability
class ObservabilityIntegrationTest extends IntegrationTestBase {

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String TRACEPARENT = "00-" + TRACE_ID + "-00f067aa0ba902b7-01";

    @Autowired AuditLogRepository auditLogRepository;
    @Autowired MeterRegistry meterRegistry;

    @Test
    void gelen_traceparent_surdurulur_ve_yanitta_doner() throws Exception {
        mvc.perform(get("/api/v1/definitions/units").with(user("ob-depo", "DEPO")).header("traceparent", TRACEPARENT))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Trace-Id", TRACE_ID))
                .andExpect(jsonPath("$.traceId").value(TRACE_ID));
    }

    @Test
    void traceparent_yoksa_yeni_iz_olusur_ve_hata_yanitinda_da_doner() throws Exception {
        String body = mvc.perform(get("/api/v1/definitions/units/987654").with(user("ob-depo", "DEPO")))
                .andExpect(status().isNotFound())
                .andExpect(header().exists("X-Trace-Id"))
                .andReturn().getResponse().getContentAsString();
        String traceId = JsonPath.read(body, "$.traceId");
        assertThat(traceId).matches("[0-9a-f]{32}").isNotEqualTo(TRACE_ID);
    }

    @Test
    void denetim_kaydina_ayni_trace_id_yazilir() throws Exception {
        String traceId = "0af7651916cd43dd8448eb211c80319c";
        String res = mvc.perform(MockMvcRequestBuilders.post("/api/v1/warehouses").with(user("ob-depo", "DEPO"))
                        .header("traceparent", "00-" + traceId + "-b7ad6b7169203331-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("code", "OB-W1", "name", "İz deposu"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long warehouseId = ((Number) JsonPath.read(res, "$.data.id")).longValue();

        // Depo oluşturma denetlenmez; ürün oluşturma denetlenir
        String units = mvc.perform(get("/api/v1/definitions/units").with(user("ob-depo", "DEPO")))
                .andReturn().getResponse().getContentAsString();
        long adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        String vats = mvc.perform(get("/api/v1/definitions/vat-rates").with(user("ob-depo", "DEPO")))
                .andReturn().getResponse().getContentAsString();
        long kdv = ((Number) JsonPath.<List<Object>>read(vats, "$.data[?(@.name == 'KDV %20')].id").get(0)).longValue();
        String product = mvc.perform(MockMvcRequestBuilders.post("/api/v1/products").with(user("ob-depo", "DEPO"))
                        .header("traceparent", "00-" + traceId + "-b7ad6b7169203332-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("code", "OB-P1", "name", "İz ürünü", "productType", "GOODS",
                                "unitId", adet, "vatRateId", kdv))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long productId = ((Number) JsonPath.read(product, "$.data.id")).longValue();

        assertThat(auditLogRepository.findByEntityTypeAndEntityIdOrderByIdAsc("PRODUCT", productId))
                .extracting(a -> a.getTraceId()).containsExactly(traceId);
        assertThat(warehouseId).isPositive();
    }

    @Test
    void yetersiz_stok_is_metrigi_sayilir() throws Exception {
        double before = meterRegistry.find("erp.stock.insufficient").counters().stream()
                .mapToDouble(c -> c.count()).sum();

        String w = mvc.perform(MockMvcRequestBuilders.post("/api/v1/warehouses").with(user("ob-depo", "DEPO"))
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("code", "OB-W2", "name", "Metrik"))))
                .andReturn().getResponse().getContentAsString();
        String units = mvc.perform(get("/api/v1/definitions/units").with(user("ob-depo", "DEPO")))
                .andReturn().getResponse().getContentAsString();
        long adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        String vats = mvc.perform(get("/api/v1/definitions/vat-rates").with(user("ob-depo", "DEPO")))
                .andReturn().getResponse().getContentAsString();
        long kdv = ((Number) JsonPath.<List<Object>>read(vats, "$.data[?(@.name == 'KDV %20')].id").get(0)).longValue();
        String p = mvc.perform(MockMvcRequestBuilders.post("/api/v1/products").with(user("ob-depo", "DEPO"))
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("code", "OB-P2", "name", "Metrik ürünü",
                                "productType", "GOODS", "unitId", adet, "vatRateId", kdv))))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(MockMvcRequestBuilders.post("/api/v1/stock/movements").with(user("ob-depo", "DEPO"))
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of(
                                "productId", ((Number) JsonPath.read(p, "$.data.id")).longValue(),
                                "warehouseId", ((Number) JsonPath.read(w, "$.data.id")).longValue(),
                                "movementType", "COUNT_ADJ", "movementDate", "2027-01-01", "quantity", -1,
                                "description", "Sayım eksiği"))))
                .andExpect(status().isUnprocessableEntity());

        double after = meterRegistry.find("erp.stock.insufficient").counters().stream()
                .mapToDouble(c -> c.count()).sum();
        assertThat(after - before).isEqualTo(1.0);
    }
}
