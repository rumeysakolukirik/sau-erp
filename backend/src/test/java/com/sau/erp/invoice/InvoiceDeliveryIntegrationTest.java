package com.sau.erp.invoice;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.common.integrator.MockIntegratorFault;
import com.sau.erp.invoice.service.InvoiceDeliveryService;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Entegratör simülasyonu: geç ulaşan belge (ENT-01) ve yanıtı gelmeyen gönderim (ENT-02). Fatura yılı 2096. */
class InvoiceDeliveryIntegrationTest extends IntegrationTestBase {

    // Alıcının VKN'si simülatörde senaryoyu seçer (application-test.yml)
    private static final String NORMAL = "9900000149";
    private static final String SLOW = "9900000116";
    private static final String LOST_RESPONSE = "9900000124";
    private static final String LOST_REQUEST = "9900000132";

    private static final RequestPostProcessor MUHASEBE = user("ent-muhasebe", "MUHASEBE");
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired InvoiceDeliveryService delivery;
    @Autowired MockIntegratorFault fault;
    @Autowired JdbcTemplate jdbc;

    private long unit;

    @BeforeEach
    void birim_bul() {
        unit = jdbc.queryForObject("select id from unit where code = 'ADET'", Long.class);
    }

    @AfterEach
    void entegratoru_ac() {
        fault.set(MockIntegratorFault.Kind.NONE);
        // Paylaşılan veritabanında yolda fatura kalmasın; diğer sınıfların sorgu turu etkilenmesin
        jdbc.update("update mock_integrator_document set deliver_at = now() - interval '1 minute'");
        delivery.checkOpen();
        delivery.checkOpen();
    }

    // ------------------------------------------------------------------ yardımcılar

    private ResultActions post(String url, Object body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(url).with(MUHASEBE)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private ResultActions action(long invoice, String action) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/api/v1/invoices/" + invoice + "/" + action).with(MUHASEBE));
    }

    private ResultActions detail(long invoice) throws Exception {
        return mvc.perform(get("/api/v1/invoices/" + invoice).with(MUHASEBE));
    }

    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
                "$.data.id")).longValue();
    }

    private long approved(String taxId) throws Exception {
        List<Long> existing = jdbc.queryForList("select id from party where tax_id = ?", Long.class, taxId);
        long party = !existing.isEmpty() ? existing.get(0) : id(post("/api/v1/parties", Map.of(
                "code", "ENT-" + SEQ.incrementAndGet(), "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                "title", "Entegratör deneme " + taxId, "taxId", taxId, "taxOffice", "Sakarya",
                "addresses", List.of(Map.of("addressType", "BILLING", "addressLine", "Çark Caddesi 1",
                        "city", "Sakarya", "isDefault", true)))));
        long invoice = id(post("/api/v1/invoices", Map.of("partyId", party, "issueDate", "2096-03-01",
                "lines", List.of(Map.of("description", "Danışmanlık", "quantity", 1, "unitId", unit,
                        "unitPrice", 100, "vatRate", 20)))));
        action(invoice, "approve").andExpect(status().isOk());
        return invoice;
    }

    private int deliveries(long invoice) {
        return jdbc.queryForObject("select coalesce(sum(deliveries), 0) from mock_integrator_document "
                + "where ettn = (select ettn from invoice where id = ?)", Integer.class, invoice);
    }

    private void sentHoursAgo(long invoice, int hours) {
        jdbc.update("update einvoice_submission set sent_at = now() - make_interval(hours => ?) where invoice_id = ?",
                hours, invoice);
    }

    private String workItems() throws Exception {
        return mvc.perform(get("/api/v1/work-items").with(MUHASEBE)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    // ------------------------------------------------------------------ testler

    @Test
    void gonderilen_fatura_kullanici_islem_yapmadan_ulasti_olur() throws Exception {
        long invoice = approved(NORMAL);
        action(invoice, "send").andExpect(jsonPath("$.data.status").value("SENT"));

        delivery.checkOpen();

        detail(invoice).andExpect(jsonPath("$.data.status").value("DELIVERED"))
                .andExpect(jsonPath("$.data.submissions[0].checkedAt").isNotEmpty());
    }

    @Test
    void gec_ulasan_belge_gonderildi_durumunda_bekler_ulasinca_ilerler() throws Exception {
        long invoice = approved(SLOW);
        action(invoice, "send").andExpect(jsonPath("$.data.status").value("SENT"));

        delivery.checkOpen();
        detail(invoice).andExpect(jsonPath("$.data.status").value("SENT"));

        jdbc.update("update mock_integrator_document set deliver_at = now() - interval '1 second' "
                + "where ettn = (select ettn from invoice where id = ?)", invoice);
        delivery.checkOpen();
        detail(invoice).andExpect(jsonPath("$.data.status").value("DELIVERED"));
    }

    @Test
    void uzun_suredir_ulasmayan_fatura_bugun_masasina_duser() throws Exception {
        long invoice = approved(SLOW);
        action(invoice, "send");
        sentHoursAgo(invoice, 23);
        assertThat(workItems()).doesNotContain("/faturalar/" + invoice + "\"");

        sentHoursAgo(invoice, 25);
        String found = workItems();
        List<String> titles = JsonPath.read(found, "$.data[?(@.link == '/faturalar/" + invoice + "')].title");
        assertThat(titles).containsExactly("Fatura alıcıya henüz ulaşmadı");
    }

    @Test
    void yaniti_kaybolan_fatura_sorgulanir_ve_ikinci_kez_gonderilmez() throws Exception {
        long invoice = approved(LOST_RESPONSE);
        action(invoice, "send").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.submissions[0].status").value("PENDING"));

        delivery.checkOpen();

        detail(invoice).andExpect(jsonPath("$.data.status").value("DELIVERED"))
                .andExpect(jsonPath("$.data.submissions", hasSize(1)))
                .andExpect(jsonPath("$.data.submissions[0].status").value("SUCCESS"))
                .andExpect(jsonPath("$.data.submissions[0].responseMessage", containsString("sorgulandı")));
        assertThat(deliveries(invoice)).isEqualTo(1);
    }

    @Test
    void entegratore_ulasmayan_fatura_sorgulandiktan_sonra_yeniden_gonderilir() throws Exception {
        long invoice = approved(LOST_REQUEST);
        action(invoice, "send").andExpect(jsonPath("$.data.submissions[0].status").value("PENDING"));
        assertThat(deliveries(invoice)).isZero();

        delivery.checkOpen();

        detail(invoice).andExpect(jsonPath("$.data.status").value("SENT"))
                .andExpect(jsonPath("$.data.submissions", hasSize(2)))
                .andExpect(jsonPath("$.data.submissions[0].status").value("FAILED"))
                .andExpect(jsonPath("$.data.submissions[0].responseCode").value("YANIT_YOK"))
                .andExpect(jsonPath("$.data.submissions[1].status").value("SUCCESS"));
        assertThat(deliveries(invoice)).isEqualTo(1);
    }

    @Test
    void sonuc_belirsizken_yeniden_gonderilemez_ve_iptal_edilemez() throws Exception {
        long invoice = approved(LOST_RESPONSE);
        action(invoice, "send");

        action(invoice, "send").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("ENT-02")));
        action(invoice, "cancel").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("ulaşmış olabilir")));
        assertThat(deliveries(invoice)).isEqualTo(1);
    }

    @Test
    void entegrator_kapaliyken_gonderim_bekler_acilinca_tamamlanir() throws Exception {
        long invoice = approved(NORMAL);
        fault.set(MockIntegratorFault.Kind.OFFLINE);
        action(invoice, "send").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submissions[0].status").value("PENDING"));
        delivery.checkOpen();
        action(invoice, "refresh-status").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("ulaşılamıyor")));

        sentHoursAgo(invoice, 1);
        List<String> titles = JsonPath.read(workItems(), "$.data[?(@.link == '/faturalar/" + invoice + "')].title");
        assertThat(titles).containsExactly("Entegratörden yanıt alınamıyor");

        fault.set(MockIntegratorFault.Kind.NONE);
        delivery.checkOpen();
        detail(invoice).andExpect(jsonPath("$.data.status").value("SENT"));
        assertThat(deliveries(invoice)).isEqualTo(1);
    }

    @Test
    void uc_kez_kaybolan_belge_hata_durumuna_gecer() throws Exception {
        long invoice = approved(LOST_REQUEST);
        action(invoice, "send");
        jdbc.update("update einvoice_submission set status = 'FAILED', response_code = 'YANIT_YOK' where invoice_id = ?", invoice);
        String xml = "insert into einvoice_submission (invoice_id, attempt_no, request_xml, status, response_code, sent_at) "
                + "values (?, ?, '<x/>', ?, ?, now() - interval '5 minutes')";
        jdbc.update(xml, invoice, 2, "FAILED", "YANIT_YOK");
        jdbc.update(xml, invoice, 3, "PENDING", null);

        delivery.checkOpen();

        detail(invoice).andExpect(jsonPath("$.data.status").value("ERROR"))
                .andExpect(jsonPath("$.data.submissions", hasSize(3)));
        action(invoice, "send").andExpect(jsonPath("$.data.status").value("SENT"));
    }

    @Test
    void yanlis_sifrede_fatura_hata_olur_kendiliginden_denenmez() throws Exception {
        long invoice = approved(NORMAL);
        fault.set(MockIntegratorFault.Kind.WRONG_CREDENTIALS);
        action(invoice, "send").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ERROR"))
                .andExpect(jsonPath("$.data.submissions[0].status").value("FAILED"))
                .andExpect(jsonPath("$.data.submissions[0].responseCode").value("BAGLANTI_AYARI"));

        fault.set(MockIntegratorFault.Kind.NONE);
        delivery.checkOpen();
        detail(invoice).andExpect(jsonPath("$.data.submissions", hasSize(1)));
        action(invoice, "send").andExpect(jsonPath("$.data.status").value("SENT"));
        assertThat(deliveries(invoice)).isEqualTo(1);
    }

    @Test
    void yanlis_sifrede_durum_sorgusu_nedeni_gosterir() throws Exception {
        long invoice = approved(SLOW);
        action(invoice, "send").andExpect(jsonPath("$.data.status").value("SENT"));
        fault.set(MockIntegratorFault.Kind.WRONG_CREDENTIALS);
        assertThat(delivery.checkOpen()).isZero();
        action(invoice, "refresh-status").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("INTEGRATOR_PASSWORD")));
    }
}
