package com.sau.erp.inbox.mail;

import com.icegreen.greenmail.user.GreenMailUser;
import com.sau.erp.inbox.UblTestDocuments;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.mail.EmailDispatcher;
import com.sau.erp.support.IntegrationTestBase;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** E-postayla gelen faturalar (EPS-04): deneme posta kutusu GreenMail'dir. */
class MailInboxIntegrationTest extends IntegrationTestBase {

    private static final String VKN = "7320000012";
    private static final String OTHER_VKN = "7320000020";
    private static final String SUPPLIER = "fatura@posta-tedarikci.test";
    private static final RequestPostProcessor MUHASEBE = user("mi-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor YONETICI = user("mi-yonetici", "YONETICI");
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MailInboxReader reader;
    @Autowired
    private MailIntakeService intake;

    private GreenMailUser mailbox;

    @BeforeEach
    void kutu() throws Exception {
        mailbox = MAILBOX.setUser("faturalar@erp.test", "faturalar", "kutu-sifresi");
        MAILBOX.purgeEmailFromAllMailboxes();
        if (jdbc.queryForObject("select count(*) from party where tax_id = ?", Integer.class, VKN) == 0) {
            post("/api/v1/parties", Map.of("code", "MI-T", "partyRole", "SUPPLIER", "legalType", "CORPORATE", "title",
                    "Posta Tedarikçi", "taxId", VKN, "email", "Fatura@Posta-Tedarikci.test"), MUHASEBE).andExpect(status().isCreated());
        }
    }

    @AfterEach
    void temizle() {
        jdbc.update("update inbox_mail_file set status = 'DISMISSED' where status in ('WAITING','QUARANTINED')");
        jdbc.update("update inbox_mail_state set last_error = null");
    }

    @Test
    void xml_fatura_kendiliginden_kutuya_duser_ayni_eposta_ikinci_kez_islenmez() throws Exception {
        String no = invoiceNo();
        deliver(SUPPLIER, Map.of("fatura.xml", xml(VKN, no)));

        assertThat(reader.fetch()).isEqualTo(new MailInboxDtos.FetchResult(1, 1, 0));
        assertThat(reader.fetch()).isEqualTo(new MailInboxDtos.FetchResult(0, 0, 0));

        assertThat(statuses(no)).containsExactly("IMPORTED");
        mvc.perform(get("/api/v1/inbox/" + document(no)).with(MUHASEBE))
                .andExpect(jsonPath("$.data.source").value("EMAIL"))
                .andExpect(jsonPath("$.data.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.data.partyCode").value("MI-T"))
                .andExpect(jsonPath("$.data.payableAmount").value(120.0))
                .andExpect(jsonPath("$.data.attachmentName").value("fatura.xml"))
                .andExpect(jsonPath("$.data.steps[0].nodeId").value("inceleme"));
        // Kutuya dokunulmaz: e-posta okundu sayılmaz
        assertThat(MAILBOX.getManagers().getImapHostManager().getInbox(mailbox).getUnseenCount()).isEqualTo(1);
    }

    @Test
    void ayni_fatura_baska_epostayla_gelirse_ikinci_kayit_acilmaz() throws Exception {
        String no = invoiceNo();
        byte[] first = xml(VKN, no);
        deliver(SUPPLIER, Map.of("a.xml", first));
        deliver(SUPPLIER, Map.of("b.xml", first));                       // aynı dosya
        deliver(SUPPLIER, Map.of("c.xml", xml(VKN, no)));                // aynı numara, başka ETTN
        reader.fetch();

        assertThat(jdbc.queryForObject("select count(*) from inbox_document where invoice_no = ?", Integer.class, no)).isEqualTo(1);
        assertThat(jdbc.queryForList("select f.status from inbox_mail_file f where f.file_name in ('a.xml','b.xml','c.xml') order by f.file_name",
                String.class)).containsExactly("IMPORTED", "DUPLICATE", "DUPLICATE");
    }

    @Test
    void es_zamanli_iki_okuma_tek_belge_acar() throws Exception {
        String no = invoiceNo();
        var mail = new IncomingMail("k".repeat(54) + "%010d".formatted(SEQ.incrementAndGet()), SUPPLIER, null, no,
                java.time.Instant.now(), false, List.of(new IncomingMail.File("es.xml", xml(VKN, no))));
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> job = () -> intake.process(mail);
            int total = 0;
            for (Future<Integer> f : pool.invokeAll(List.of(job, job))) {
                total += f.get();
            }
            assertThat(total).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject("select count(*) from inbox_document where invoice_no = ?", Integer.class, no)).isEqualTo(1);
    }

    @Test
    void pdf_elle_tamamlanir_ayni_epostadaki_xml_varsa_ona_eklenir() throws Exception {
        String no = invoiceNo();
        deliver(SUPPLIER, Map.of("tek.pdf", pdf()));
        String both = invoiceNo();
        Map<String, byte[]> pair = new LinkedHashMap<>();
        pair.put("goruntu.pdf", pdf());
        pair.put("fatura.xml", xml(VKN, both));
        deliver(SUPPLIER, pair);
        reader.fetch();

        mvc.perform(get("/api/v1/inbox/" + document(both)).with(MUHASEBE))
                .andExpect(jsonPath("$.data.attachmentName").value("goruntu.pdf"))
                .andExpect(jsonPath("$.data.hasXml").value(true));

        long file = fileId("tek.pdf");
        mvc.perform(get("/api/v1/inbox-mail/" + file).with(MUHASEBE))
                .andExpect(jsonPath("$.data.status").value("WAITING"))
                .andExpect(jsonPath("$.data.partyTaxId").value(VKN));
        post("/api/v1/inbox-mail/" + file + "/complete", manual(both), MUHASEBE).andExpect(status().isUnprocessableEntity());
        post("/api/v1/inbox-mail/" + file + "/complete", manual(no), YONETICI).andExpect(status().isForbidden());
        post("/api/v1/inbox-mail/" + file + "/complete", manual(no), MUHASEBE).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.source").value("EMAIL"))
                .andExpect(jsonPath("$.data.attachmentName").value("tek.pdf"));
        post("/api/v1/inbox-mail/" + file + "/complete", manual(no), MUHASEBE).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void taninmayan_gonderen_karantinada_bekler_onaylaninca_butun_ekleri_islenir() throws Exception {
        String no = invoiceNo();
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("yabanci.pdf", pdf());
        files.put("yabanci.xml", xml(VKN, no));
        deliver("bilinmeyen@baska.test", files);
        reader.fetch();

        assertThat(fileStatus("yabanci.xml")).isEqualTo("QUARANTINED");
        assertThat(jdbc.queryForObject("select count(*) from inbox_document where invoice_no = ?", Integer.class, no)).isZero();

        post("/api/v1/inbox-mail/" + fileId("yabanci.pdf") + "/release", null, MUHASEBE).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IMPORTED"))
                .andExpect(jsonPath("$.data.inboxInvoiceNo").value(no));
        assertThat(fileStatus("yabanci.xml")).isEqualTo("IMPORTED");
        assertThat(jdbc.queryForObject("select count(*) from audit_log where entity_type = 'INBOX_MAIL' and action = 'MAIL_RELEASE' and entity_id = ?",
                Integer.class, fileId("yabanci.xml"))).isEqualTo(1);
    }

    @Test
    void adres_taklidi_ve_baskasinin_vkn_si_karantinaya_duser() throws Exception {
        MimeMessage forged = message(SUPPLIER, Map.of("taklit.xml", xml(VKN, invoiceNo())));
        forged.setHeader("Authentication-Results", "mx.kutu.test; spf=pass; dmarc=fail header.from=posta-tedarikci.test");
        mailbox.deliver(forged);
        deliver(SUPPLIER, Map.of("baska-vkn.xml", xml(OTHER_VKN, invoiceNo())));
        reader.fetch();

        assertThat(fileStatus("taklit.xml")).isEqualTo("QUARANTINED");
        assertThat(fileStatus("baska-vkn.xml")).isEqualTo("QUARANTINED");
        post("/api/v1/inbox-mail/" + fileId("taklit.xml") + "/dismiss", null, MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("DISMISSED"));
    }

    @Test
    void uygun_olmayan_dosyalar_nedeniyle_reddedilir_kendi_epostamiz_ve_eksiz_eposta_atlanir() throws Exception {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("sahte.pdf", "<html>PDF değil</html>".getBytes(StandardCharsets.UTF_8));
        files.put("program.exe", new byte[]{'M', 'Z'});
        files.put("irsaliye.xml", "<DespatchAdvice/>".getBytes(StandardCharsets.UTF_8));
        files.put("buyuk.pdf", java.util.Arrays.copyOf(pdf(), 10 * 1024 * 1024 + 1));
        files.put("disari.xml", ("<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><Invoice>&x;</Invoice>").getBytes(StandardCharsets.UTF_8));
        deliver(SUPPLIER, files);
        MimeMessage own = message(SUPPLIER, Map.of("kendi.pdf", pdf()));
        own.setHeader(EmailDispatcher.ERP_HEADER, "1");
        mailbox.deliver(own);
        deliver(SUPPLIER, Map.of());

        assertThat(reader.fetch()).isEqualTo(new MailInboxDtos.FetchResult(1, 5, 0));
        assertThat(files.keySet()).allSatisfy(f -> assertThat(fileStatus(f)).as(f).isEqualTo("REJECTED"));
        assertThat(reason("buyuk.pdf")).contains("10 MB");
        assertThat(reason("program.exe")).contains("XML ve PDF");
        assertThat(jdbc.queryForObject("select count(*) from inbox_mail_file where file_name = 'kendi.pdf'", Integer.class)).isZero();
    }

    @Test
    void turkce_kodlamali_xml_bozulmadan_okunur() throws Exception {
        String no = invoiceNo();
        String text = new String(xml(VKN, no), StandardCharsets.UTF_8).replaceFirst("(?i)encoding=\"utf-8\"", "encoding=\"ISO-8859-9\"");
        assertThat(text).contains("ISO-8859-9");
        deliver(SUPPLIER, Map.of("latin5.xml", text.getBytes(Charset.forName("ISO-8859-9"))));
        reader.fetch();
        assertThat(jdbc.queryForObject("select sender_title from inbox_document where invoice_no = ?", String.class, no))
                .isEqualTo("Posta Tedarikçi Şti.");
    }

    @Test
    void epostayla_gelen_e_faturanin_asli_gelince_ayni_belge_resmi_olur() throws Exception {
        String no = invoiceNo();
        byte[] content = xml(VKN, no);
        deliver(SUPPLIER, Map.of("on-gelen.xml", content));
        reader.fetch();
        long doc = document(no);

        post("/api/v1/inbox/e-invoices", Map.of("xml", new String(content, StandardCharsets.UTF_8)), MUHASEBE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(doc))
                .andExpect(jsonPath("$.data.source").value("E_INVOICE"))
                .andExpect(jsonPath("$.data.lines.length()").value(1))
                .andExpect(jsonPath("$.data.steps.length()").value(1));
        post("/api/v1/inbox/e-invoices", Map.of("xml", new String(content, StandardCharsets.UTF_8)), MUHASEBE)
                .andExpect(status().isConflict());
    }

    @Test
    void sifre_yanlissa_nedeni_ekranda_ve_bugun_masasinda_gorunur() throws Exception {
        mailbox.setPassword("degisti");
        try {
            post("/api/v1/inbox-mail/fetch", null, MUHASEBE).andExpect(status().isUnprocessableEntity());
        } finally {
            mailbox.setPassword("kutu-sifresi");
        }
        mvc.perform(get("/api/v1/inbox-mail/state").with(YONETICI)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configured").value(true))
                .andExpect(jsonPath("$.data.lastError").value(org.hamcrest.Matchers.containsString("şifreyi kabul etmedi")));
        post("/api/v1/inbox-mail/fetch", null, MUHASEBE).andExpect(status().isOk());
        mvc.perform(get("/api/v1/inbox-mail/state").with(YONETICI)).andExpect(jsonPath("$.data.lastError").doesNotExist());
        mvc.perform(get("/api/v1/inbox-mail").with(user("mi-satis", "SATIS"))).andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ yardımcılar

    private void deliver(String from, Map<String, byte[]> files) throws Exception {
        mailbox.deliver(message(from, files));
    }

    private static MimeMessage message(String from, Map<String, byte[]> files) throws Exception {
        MimeMessage m = new MimeMessage(Session.getInstance(new Properties()));
        MimeMessageHelper h = new MimeMessageHelper(m, true, "UTF-8");
        h.setFrom(new InternetAddress(from, "Gönderen Şirket", "UTF-8"));
        h.setTo("faturalar@erp.test");
        h.setSubject("Faturanız");
        h.setText("Faturanız ektedir.");
        for (var f : files.entrySet()) {
            h.addAttachment(f.getKey(), new ByteArrayResource(f.getValue()), "application/octet-stream");
        }
        m.saveChanges();
        return m;
    }

    private static byte[] xml(String vkn, String no) {
        return UblTestDocuments.incoming(vkn, "Posta Tedarikçi Şti.", no, InvoiceProfile.TICARIFATURA, "YOK", "1", "100")
                .getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] pdf() {
        return ("%PDF-1.4\n% deneme " + SEQ.incrementAndGet()).getBytes(StandardCharsets.UTF_8);
    }

    private static String invoiceNo() {
        return "PST2027%09d".formatted(SEQ.incrementAndGet());
    }

    private static Map<String, Object> manual(String no) {
        return Map.of("source", "EMAIL", "senderTaxId", VKN, "invoiceNo", no, "issueDate", LocalDate.now().toString(),
                "lines", List.of(Map.of("description", "Kargo", "quantity", 1, "unitPrice", "250", "vatRate", 20)));
    }

    private List<String> statuses(String invoiceNo) {
        return jdbc.queryForList("select f.status from inbox_mail_file f join inbox_document d on d.id = f.inbox_document_id "
                + "where d.invoice_no = ?", String.class, invoiceNo);
    }

    private String fileStatus(String fileName) {
        return jdbc.queryForObject("select status from inbox_mail_file where file_name = ?", String.class, fileName);
    }

    private String reason(String fileName) {
        return jdbc.queryForObject("select reason from inbox_mail_file where file_name = ?", String.class, fileName);
    }

    private long fileId(String fileName) {
        return jdbc.queryForObject("select id from inbox_mail_file where file_name = ?", Long.class, fileName);
    }

    private long document(String invoiceNo) {
        return jdbc.queryForObject("select id from inbox_document where invoice_no = ?", Long.class, invoiceNo);
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }
}
