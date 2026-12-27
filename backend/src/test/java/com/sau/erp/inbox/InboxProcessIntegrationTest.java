package com.sau.erp.inbox;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.ErpApplication;
import com.sau.erp.inbox.service.InboxDecisionService;
import com.sau.erp.inbox.service.InboxScheduler;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kie.kogito.process.Processes;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Gelen fatura onayının jBPM süreci (AKS-01, AKS-03, BR-11, BR-13). */
class InboxProcessIntegrationTest extends IntegrationTestBase {

    private static final String VKN = "7310000006";
    private static final RequestPostProcessor MUHASEBE = user("ap-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor YONETICI = user("ap-yonetici", "YONETICI");
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private InboxDecisionService decisions;
    @Autowired
    private InboxScheduler scheduler;
    @Autowired
    private PlatformTransactionManager transactions;

    @BeforeEach
    void tedarikci() throws Exception {
        if (jdbc.queryForObject("select count(*) from party where tax_id = ?", Integer.class, VKN) == 0) {
            post("/api/v1/parties", Map.of("code", "AP-T", "partyRole", "SUPPLIER", "legalType", "CORPORATE",
                    "title", "Süreç Tedarikçi", "taxId", VKN), MUHASEBE).andExpect(status().isCreated());
        }
        for (var u : List.of(MUHASEBE, YONETICI)) {
            mvc.perform(get("/api/v1/me").with(u)).andExpect(status().isOk());
        }
        jdbc.update("update app_user set notification_email = username || '@example.com' where username like 'ap-%'");
    }

    @Test
    void limit_dahil_muhasebe_kabulu_yonetici_adimini_atlar() throws Exception {
        long doc = receive("50000");       // KDV dahil 60.000: limitin üstü
        accept(doc, MUHASEBE).andExpect(jsonPath("$.data.status").value("PENDING_APPROVAL"));

        long exact = receiveManual("50000.00");
        accept(exact, MUHASEBE).andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.steps.length()").value(2))
                .andExpect(jsonPath("$.data.steps[1].nodeId").value("aktarim"));
        long above = receiveManual("50000.01");
        accept(above, MUHASEBE).andExpect(jsonPath("$.data.status").value("PENDING_APPROVAL"));
        long byManager = receiveManual("90000.00");
        accept(byManager, YONETICI).andExpect(jsonPath("$.data.status").value("ACCEPTED"));
    }

    @Test
    void her_adimda_kisi_ve_zaman_gorunur_surec_aktarimla_biter() throws Exception {
        long doc = receive("60000");
        detail(doc).andExpect(jsonPath("$.data.steps.length()").value(1))
                .andExpect(jsonPath("$.data.steps[0].name").value("Muhasebe incelemesi"))
                .andExpect(jsonPath("$.data.steps[0].role").value("MUHASEBE"))
                .andExpect(jsonPath("$.data.steps[0].completedAt").doesNotExist());

        accept(doc, MUHASEBE).andExpect(jsonPath("$.data.steps[0].completedByName").value("ap-muhasebe"))
                .andExpect(jsonPath("$.data.steps[0].completedAt").exists())
                .andExpect(jsonPath("$.data.steps[1].name").value("Yönetici onayı"))
                .andExpect(jsonPath("$.data.steps[1].role").value("YONETICI"));
        accept(doc, MUHASEBE).andExpect(status().isForbidden());
        accept(doc, YONETICI).andExpect(jsonPath("$.data.status").value("ACCEPTED"));
        assertThat(running(doc)).isTrue();

        post("/api/v1/inbox/" + doc + "/register", Map.of("receiveStock", false), MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("REGISTERED"))
                .andExpect(jsonPath("$.data.steps.length()").value(3))
                .andExpect(jsonPath("$.data.steps[1].completedByName").value("ap-yonetici"))
                .andExpect(jsonPath("$.data.steps[1].result").value("KABUL"))
                .andExpect(jsonPath("$.data.steps[2].result").value("AKTARILDI"))
                .andExpect(jsonPath("$.data.steps[2].completedAt").exists());
        assertThat(running(doc)).isFalse();
    }

    @Test
    void ret_ile_surec_biter_bekleyen_onayi_yalnizca_yonetici_reddeder() throws Exception {
        long doc = receive("60000");
        accept(doc, MUHASEBE);
        post("/api/v1/inbox/" + doc + "/reject", Map.of("reason", "Yanlış fiyat"), MUHASEBE).andExpect(status().isForbidden());
        assertThat(running(doc)).isTrue();
        post("/api/v1/inbox/" + doc + "/reject", Map.of("reason", "Yanlış fiyat"), YONETICI)
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.steps[1].result").value("RED"));
        assertThat(running(doc)).isFalse();
        accept(doc, YONETICI).andExpect(status().is4xxClientError());
    }

    /** Aynı veritabanına bağlanan ikinci uygulama, sürecin bellekte değil veritabanında durduğunu gösterir. */
    @Test
    void uygulama_yeniden_baslayinca_surec_kaldigi_yerden_surer() throws Exception {
        long doc = receive("60000");
        accept(doc, MUHASEBE);
        String instance = instanceOf(doc);
        try (var fresh = new SpringApplicationBuilder(ErpApplication.class).profiles("test").run("--server.port=0",
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(), "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword())) {
            var waiting = fresh.getBean(Processes.class).processById("gelenFaturaOnayi").instances().findById(instance).orElseThrow();
            assertThat(waiting.workItems()).singleElement()
                    .satisfies(w -> assertThat(w.getParameters().get("TaskName")).isEqualTo("yoneticiOnayi"));
            fresh.getBean(InboxDecisionService.class).autoAcceptExpired(expire(doc));
        }
        detail(doc).andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.steps[1].result").value("SURE_DOLDU"))
                .andExpect(jsonPath("$.data.steps[2].nodeId").value("aktarim"));
    }

    @Test
    void islem_geri_alinirsa_surec_de_geri_alinir() throws Exception {
        long doc = receive("60000");
        LocalDate today = expire(doc);
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            assertThat(decisions.autoAcceptExpired(today)).isPositive();
            tx.setRollbackOnly();
        });
        detail(doc).andExpect(jsonPath("$.data.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.data.steps.length()").value(1))
                .andExpect(jsonPath("$.data.steps[0].completedAt").doesNotExist());
        accept(doc, YONETICI).andExpect(jsonPath("$.data.steps[1].nodeId").value("aktarim"));
    }

    @Test
    void suresi_yaklasan_belge_bekleten_kisiye_bir_kez_hatirlatilir() throws Exception {
        // Görev kilidi (ShedLock) aşılır: art arda çalışsa da ikinci e-postayı işin kendisi önlemelidir
        InboxScheduler scheduler = AopTestUtils.getTargetObject(this.scheduler);
        long doc = receive("60000");
        scheduler.remindDeadlines();
        assertThat(reminders(doc)).isEmpty();                       // son güne 8 gün var

        jdbc.update("update inbox_document set response_deadline = ? where id = ?", today().plusDays(2), doc);
        scheduler.remindDeadlines();
        scheduler.remindDeadlines();
        assertThat(reminders(doc)).containsExactly("ap-muhasebe@example.com");

        accept(doc, MUHASEBE);
        scheduler.remindDeadlines();
        assertThat(reminders(doc)).containsExactly("ap-muhasebe@example.com", "ap-yonetici@example.com");
        accept(doc, YONETICI).andExpect(jsonPath("$.data.steps.length()").value(3));
    }

    @Test
    void surecten_once_alinmis_belge_kaldigi_adimdan_surer() throws Exception {
        long doc = receive("60000");
        accept(doc, MUHASEBE);
        String old = instanceOf(doc);
        jdbc.update("update inbox_document set process_instance_id = null where id = ?", doc);
        jdbc.update("delete from process_step where process_instance_id = ?", old);
        jdbc.update("delete from process_instances where id = ?", old);

        accept(doc, YONETICI).andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.steps[0].completedByName").value("ap-muhasebe"))
                .andExpect(jsonPath("$.data.steps[1].completedByName").value("ap-yonetici"))
                .andExpect(jsonPath("$.data.steps[2].nodeId").value("aktarim"));
    }

    @Test
    void surec_motorunun_rest_uclari_kapali() throws Exception {
        mvc.perform(get("/gelenFaturaOnayi").with(YONETICI)).andExpect(status().isNotFound());
        mvc.perform(get("/usertasks/instance").with(YONETICI)).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ yardımcılar

    private long receive(String price) throws Exception {
        return id(post("/api/v1/inbox/e-invoices", Map.of("xml", UblTestDocuments.incoming(VKN, "Süreç Tedarikçi",
                "SRC2027%09d".formatted(SEQ.incrementAndGet()), InvoiceProfile.TICARIFATURA, "YOK", "1", price)), MUHASEBE)
                .andExpect(status().isCreated()));
    }

    /** Ödenecek tutarı kuruşu kuruşuna verilen kâğıt fatura (KDV %0). */
    private long receiveManual(String amount) throws Exception {
        return id(post("/api/v1/inbox", Map.of("source", "PAPER", "senderTaxId", VKN, "invoiceNo",
                "KGT-" + SEQ.incrementAndGet(), "issueDate", today().toString(), "lines", List.of(Map.of(
                        "description", "Danışmanlık", "quantity", 1, "unitPrice", amount, "vatRate", 0))), MUHASEBE)
                .andExpect(status().isCreated()));
    }

    private ResultActions accept(long doc, RequestPostProcessor as) throws Exception {
        return post("/api/v1/inbox/" + doc + "/accept", null, as);
    }

    private ResultActions detail(long doc) throws Exception {
        return mvc.perform(get("/api/v1/inbox/" + doc).with(MUHASEBE)).andExpect(status().isOk());
    }

    private String instanceOf(long doc) {
        return jdbc.queryForObject("select process_instance_id from inbox_document where id = ?", String.class, doc);
    }

    private boolean running(long doc) {
        return jdbc.queryForObject("select count(*) from process_instances where id = ?", Integer.class, instanceOf(doc)) == 1;
    }

    private List<String> reminders(long doc) {
        return jdbc.queryForList("select recipient from email_message where kind = 'DEADLINE' and event_key like ? "
                + "and recipient like 'ap-%' order by id", String.class, "inbox-deadline:" + doc + ":%");
    }

    /** Belgenin süresini dünde bitirir; bugünü döner. */
    private LocalDate expire(long doc) {
        jdbc.update("update inbox_document set response_deadline = ? where id = ?", today().minusDays(1), doc);
        return today();
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Europe/Istanbul"));
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private static long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.data.id")).longValue();
    }
}
