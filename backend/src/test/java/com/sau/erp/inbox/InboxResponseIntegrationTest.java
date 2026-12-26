package com.sau.erp.inbox;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.common.integrator.MockIntegratorFault;
import com.sau.erp.common.integrator.MockIntegratorFault.Kind;
import com.sau.erp.inbox.service.InboxDecisionService;
import com.sau.erp.inbox.service.InboxResponseService;
import com.sau.erp.invoice.domain.InvoiceProfile;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Gelen faturaya verilen kabul/ret yanıtı: karar kalıcı olmadan dışarı çıkmaz, çıkınca da kaybolmaz (ENT-03). */
class InboxResponseIntegrationTest extends IntegrationTestBase {

    private static final String VKN = "6402011738";
    private static final RequestPostProcessor MUHASEBE = user("yk-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor DEPO = user("yk-depo", "DEPO");
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired InboxDecisionService decisions;
    @Autowired InboxResponseService responses;
    @Autowired MockIntegratorFault fault;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;

    @BeforeEach
    void tedarikci() throws Exception {
        if (jdbc.queryForObject("select count(*) from party where tax_id = ?", Integer.class, VKN) == 0) {
            post("/api/v1/parties", Map.of("code", "YK-T", "partyRole", "SUPPLIER", "legalType", "CORPORATE",
                    "title", "Yanıt Tedarikçi", "taxId", VKN), MUHASEBE).andExpect(status().isCreated());
        }
    }

    @AfterEach
    void bekleyen_yanit_birakma() {
        fault.set(Kind.NONE);
        jdbc.update("delete from inbox_response where status <> 'SENT'");
    }

    // ------------------------------------------------------------------ karar ile yanıtın birlikteliği

    @Test
    void karar_geri_alinirsa_disari_yanit_gitmez() throws Exception {
        long doc = receive();
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            decisions.accept(doc);
            assertThat(rows(doc)).isEqualTo(1);
            tx.setRollbackOnly();
        });
        responses.deliverDue();

        detail(doc).andExpect(jsonPath("$.data.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.data.response").doesNotExist());
        assertThat(delivered(doc)).isEmpty();
    }

    @Test
    void karar_yazilirken_veritabani_hatasi_olursa_yanit_gitmez() throws Exception {
        long doc = receive();
        jdbc.update("insert into inbox_response (inbox_document_id, ettn, accepted, next_attempt_at) "
                + "select id, ettn, true, now() + interval '1 day' from inbox_document where id = ?", doc);

        assertThat(accept(doc).andReturn().getResponse().getStatus()).isGreaterThanOrEqualTo(400);

        detail(doc).andExpect(jsonPath("$.data.status").value("IN_REVIEW"));
        assertThat(delivered(doc)).isEmpty();
    }

    @Test
    void ayni_anda_gelen_kabul_ve_retten_yalnizca_biri_gecerli_olur() throws Exception {
        for (int i = 0; i < 5; i++) {
            long doc = receive();
            List<Integer> codes = together(
                    () -> accept(doc).andReturn().getResponse().getStatus(),
                    () -> reject(doc).andReturn().getResponse().getStatus());

            assertThat(codes).containsExactlyInAnyOrder(200, 422);
            boolean accepted = "ACCEPTED".equals(jdbc.queryForObject("select status from inbox_document where id = ?",
                    String.class, doc));
            assertThat(delivered(doc)).containsExactly(Map.of("accepted", accepted, "deliveries", 1));
        }
    }

    @Test
    void verilmis_karar_ikinci_kez_verilemez() throws Exception {
        long doc = receive();
        accept(doc).andExpect(status().isOk()).andExpect(jsonPath("$.data.response.status").value("SENT"))
                .andExpect(jsonPath("$.data.response.accepted").value(true));
        reject(doc).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("zaten karar verilmiş")));
    }

    // ------------------------------------------------------------------ geçici hata

    @Test
    void entegrator_kapaliyken_karar_kaydedilir_acilinca_yanit_gider() throws Exception {
        long doc = receive();
        fault.set(Kind.OFFLINE);
        reject(doc).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.response.status").value("PENDING"))
                .andExpect(jsonPath("$.data.response.message", containsString("bağlanılamadı")))
                .andExpect(jsonPath("$.data.responseSentAt").doesNotExist());

        fault.set(Kind.NONE);
        responses.deliverDue();   // deneme zamanı gelmedi
        assertThat(delivered(doc)).isEmpty();
        due(doc);
        responses.deliverDue();

        detail(doc).andExpect(jsonPath("$.data.response.status").value("SENT"))
                .andExpect(jsonPath("$.data.response.attempts").value(2))
                .andExpect(jsonPath("$.data.responseSentAt").exists());
        assertThat(delivered(doc)).containsExactly(Map.of("accepted", false, "deliveries", 1));
    }

    @Test
    void denemelerin_arasi_acilir() throws Exception {
        long doc = receive();
        fault.set(Kind.OFFLINE);
        accept(doc);
        List<Long> waits = new ArrayList<>(List.of(waitMinutes(doc)));
        for (int i = 0; i < 5; i++) {
            due(doc);
            responses.deliverDue();
            waits.add(waitMinutes(doc));
        }
        assertThat(waits).containsExactly(1L, 5L, 15L, 30L, 60L, 60L);
    }

    @Test
    void sonucu_yolda_kaybolan_yanit_karsi_tarafa_ikinci_kez_iletilmez() throws Exception {
        long doc = receive();
        fault.set(Kind.LOST_RESPONSE);
        accept(doc).andExpect(jsonPath("$.data.response.status").value("PENDING"));

        fault.set(Kind.NONE);
        due(doc);
        responses.deliverDue();

        detail(doc).andExpect(jsonPath("$.data.response.status").value("SENT"));
        assertThat(delivered(doc)).containsExactly(Map.of("accepted", true, "deliveries", 1));
    }

    @Test
    void iki_uygulama_kopyasi_ayni_yaniti_iki_kez_gondermez() throws Exception {
        fault.set(Kind.OFFLINE);
        List<Long> docs = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            long doc = receive();
            accept(doc);
            due(doc);
            docs.add(doc);
        }
        fault.set(Kind.NONE);

        List<Integer> sent = together(responses::deliverDue, responses::deliverDue);

        assertThat(sent.stream().mapToInt(Integer::intValue).sum()).isEqualTo(8);
        for (long doc : docs) {
            assertThat(delivered(doc)).containsExactly(Map.of("accepted", true, "deliveries", 1));
            detail(doc).andExpect(jsonPath("$.data.response.attempts").value(2));
        }
    }

    @Test
    void uzun_sure_iletilemeyen_ret_yasal_son_gunuyle_bugun_masasina_duser() throws Exception {
        long doc = receive();
        fault.set(Kind.OFFLINE);
        reject(doc);
        assertThat(workItems(doc)).isEmpty();

        jdbc.update("update inbox_response set created_at = now() - interval '16 minutes' where inbox_document_id = ?", doc);
        assertThat(workItems(doc)).singleElement().satisfies(w -> {
            assertThat(w.get("title")).isEqualTo("Ret yanıtı hâlâ iletilemiyor");
            assertThat(w.get("legalDeadline")).isNotNull();
        });
    }

    // ------------------------------------------------------------------ kalıcı hata

    @Test
    void yanlis_sifrede_yeniden_denenmez_kullanici_duzeltip_gonderir() throws Exception {
        long doc = receive();
        fault.set(Kind.WRONG_CREDENTIALS);
        accept(doc).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.response.status").value("FAILED"))
                .andExpect(jsonPath("$.data.response.message", containsString("INTEGRATOR_PASSWORD")));
        assertThat(workItems(doc)).singleElement()
                .satisfies(w -> assertThat(w.get("title")).isEqualTo("Kabul yanıtı iletilemedi, yeniden gönderin"));

        fault.set(Kind.NONE);
        due(doc);
        responses.deliverDue();
        assertThat(delivered(doc)).isEmpty();

        post("/api/v1/inbox/" + doc + "/resend-response", null, DEPO).andExpect(status().isForbidden());
        post("/api/v1/inbox/" + doc + "/resend-response", null, MUHASEBE).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.response.status").value("SENT"));
        post("/api/v1/inbox/" + doc + "/resend-response", null, MUHASEBE).andExpect(status().isUnprocessableEntity());
        assertThat(workItems(doc)).isEmpty();
        assertThat(delivered(doc)).containsExactly(Map.of("accepted", true, "deliveries", 1));
    }

    @Test
    void entegratorun_geri_cevirdigi_yanitin_nedeni_gorunur() throws Exception {
        long doc = receive();
        jdbc.update("insert into mock_integrator_response (ettn, accepted) select ettn, true from inbox_document where id = ?", doc);

        reject(doc).andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.response.status").value("FAILED"))
                .andExpect(jsonPath("$.data.response.message", containsString("farklı bir yanıt")))
                .andExpect(jsonPath("$.data.responseSentAt").doesNotExist());
    }

    // ------------------------------------------------------------------ yardımcılar

    private long receive() throws Exception {
        String xml = UblTestDocuments.incoming(VKN, "Yanıt Tedarikçi", "YNT2027%09d".formatted(SEQ.incrementAndGet()),
                InvoiceProfile.TICARIFATURA, "YOK", "1", "100");
        String body = post("/api/v1/inbox/e-invoices", Map.of("xml", xml), MUHASEBE).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private ResultActions accept(long doc) throws Exception {
        return post("/api/v1/inbox/" + doc + "/accept", null, MUHASEBE);
    }

    private ResultActions reject(long doc) throws Exception {
        return post("/api/v1/inbox/" + doc + "/reject", Map.of("reason", "Sipariş edilmedi"), MUHASEBE);
    }

    private ResultActions detail(long doc) throws Exception {
        return mvc.perform(get("/api/v1/inbox/" + doc).with(MUHASEBE)).andExpect(status().isOk());
    }

    private int rows(long doc) {
        return jdbc.queryForObject("select count(*) from inbox_response where inbox_document_id = ?", Integer.class, doc);
    }

    /** Entegratörün defterindeki yanıtlar. */
    private List<Map<String, Object>> delivered(long doc) {
        return jdbc.queryForList("select accepted, deliveries from mock_integrator_response "
                + "where ettn = (select ettn from inbox_document where id = ?)", doc);
    }

    private void due(long doc) {
        jdbc.update("update inbox_response set next_attempt_at = now() - interval '1 second' where inbox_document_id = ?", doc);
    }

    private long waitMinutes(long doc) {
        return jdbc.queryForObject("select round(extract(epoch from next_attempt_at - now()) / 60) "
                + "from inbox_response where inbox_document_id = ?", Long.class, doc);
    }

    private List<Map<String, Object>> workItems(long doc) throws Exception {
        String body = mvc.perform(get("/api/v1/work-items").with(MUHASEBE)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data[?(@.type == 'INBOX_RESPONSE' && @.link == '/gelen-kutusu/" + doc + "')]");
    }

    @SafeVarargs
    private static <R> List<R> together(Callable<R>... calls) throws Exception {
        CyclicBarrier start = new CyclicBarrier(calls.length);
        try (var pool = Executors.newFixedThreadPool(calls.length)) {
            var futures = new ArrayList<java.util.concurrent.Future<R>>();
            for (Callable<R> call : calls) {
                futures.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return call.call();
                }));
            }
            List<R> results = new ArrayList<>();
            for (var f : futures) {
                results.add(f.get(30, TimeUnit.SECONDS));
            }
            return results;
        }
    }
}
