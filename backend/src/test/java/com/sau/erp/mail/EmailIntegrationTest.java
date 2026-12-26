package com.sau.erp.mail;

import com.icegreen.greenmail.util.GreenMailUtil;
import com.jayway.jsonpath.JsonPath;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.sau.erp.inbox.UblTestDocuments;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.support.IntegrationTestBase;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** E-posta uçtan uca: kayıt kuyruğa yazılır, gerçek SMTP ile gönderilir, alıcı kutusunda okunur. */
class EmailIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("ml-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor YONETICI = user("ml-yonetici", "YONETICI");
    private static final RequestPostProcessor SATIS = user("ml-satis", "SATIS");
    private static final RequestPostProcessor DEPO = user("ml-depo", "DEPO");
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Istanbul"));

    @Autowired
    private EmailDispatcher dispatcher;
    @Autowired
    private EmailOutbox outbox;
    @Autowired
    private NotificationService notifications;
    @Autowired
    private ReminderService reminders;
    @Autowired
    private JdbcTemplate jdbc;

    // ------------------------------------------------------------------ yardımcılar

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions send(String method, String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.request(org.springframework.http.HttpMethod.valueOf(method), url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private static long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r), "$.data.id")).longValue();
    }

    private void address(RequestPostProcessor as, String email, boolean summary) throws Exception {
        send("GET", "/api/v1/me", null, as);   // rol, oturum açılırken kaydedilir
        send("PUT", "/api/v1/me/notifications", Map.of("email", email, "approvals", true, "dailySummary", summary), as)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.effectiveEmail").value(email));
    }

    private void deliver() {
        while (dispatcher.dispatchDue() > 0) {
            // kuyruk boşalana kadar
        }
    }

    private static List<MimeMessage> inboxOf(String email) throws Exception {
        List<MimeMessage> found = new ArrayList<>();
        for (MimeMessage m : SMTP.getReceivedMessages()) {
            if (m.getAllRecipients()[0].toString().equals(email)) {
                found.add(m);
            }
        }
        return found;
    }

    /** İletideki ilk uygun parçanın içeriği. */
    private static Object part(Part p, String type) throws Exception {
        if (p.isMimeType(type)) {
            return p.isMimeType("text/*") ? p.getContent() : p.getInputStream().readAllBytes();
        }
        if (p.isMimeType("multipart/*")) {
            Multipart mp = (Multipart) p.getContent();
            for (int i = 0; i < mp.getCount(); i++) {
                Object found = part(mp.getBodyPart(i), type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private long customer(String code, String vkn, String email) throws Exception {
        Map<String, Object> b = new HashMap<>(Map.of("code", code, "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                "title", code + " Işıl Ticaret A.Ş.", "taxId", vkn, "taxOffice", "Sakarya"));
        b.put("email", email);
        return id(send("POST", "/api/v1/parties", b, MUHASEBE).andExpect(status().isCreated()));
    }

    /** Onaylı fatura. Kendi yılının serisinde kesilir (BR-04 diğer testleri etkilemesin), tarihleri sonradan ayarlanır. */
    private long invoice(long partyId, LocalDate due) throws Exception {
        String units = body(send("GET", "/api/v1/definitions/units", null, DEPO));
        long adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        String vats = body(send("GET", "/api/v1/definitions/vat-rates", null, DEPO));
        long kdv = ((Number) JsonPath.<List<Object>>read(vats, "$.data[?(@.name == 'KDV %20')].id").get(0)).longValue();
        long product = id(send("POST", "/api/v1/products", Map.of("code", "ML-P" + partyId + "-" + due, "name", "Danışmanlık hizmeti",
                "productType", "SERVICE", "unitId", adet, "vatRateId", kdv, "trackStock", false), DEPO).andExpect(status().isCreated()));
        long inv = id(send("POST", "/api/v1/invoices", Map.of("partyId", partyId, "issueDate", "2071-01-01",
                "lines", List.of(Map.of("productId", product, "quantity", 1, "unitPrice", 1000))), SATIS)
                .andExpect(status().isCreated()));
        send("POST", "/api/v1/invoices/" + inv + "/approve", null, MUHASEBE).andExpect(status().isOk());
        jdbc.update("update invoice set issue_date = least(issue_date, ?), due_date = ? where id = ?", due, due, inv);
        return inv;
    }

    // ------------------------------------------------------------------ testler

    @Test
    void limit_ustu_gelen_fatura_yoneticinin_kutusuna_duser_karar_muhasebeye_bildirilir() throws Exception {
        address(YONETICI, "yonetici@onay.test", false);
        address(MUHASEBE, "muhasebe@onay.test", false);
        send("POST", "/api/v1/parties", Map.of("code", "ML-T1", "partyRole", "SUPPLIER", "legalType", "CORPORATE",
                "title", "Şişli Çelik A.Ş.", "taxId", "7123450030"), MUHASEBE).andExpect(status().isCreated());
        String xml = UblTestDocuments.incoming("7123450030", "Şişli Çelik A.Ş.", "SCL2027000000001",
                InvoiceProfile.TEMELFATURA, "ML-YOK", "1", "60000");
        long doc = id(send("POST", "/api/v1/inbox/e-invoices", Map.of("xml", xml), MUHASEBE).andExpect(status().isCreated()));

        send("POST", "/api/v1/inbox/" + doc + "/accept", null, MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("PENDING_APPROVAL"));
        deliver();

        List<MimeMessage> mails = inboxOf("yonetici@onay.test");
        assertThat(mails).hasSize(1);
        assertThat(mails.get(0).getSubject()).isEqualTo("Onay bekliyor: Şişli Çelik A.Ş., 72.000,00 TL");
        assertThat((String) part(mails.get(0), "text/html")).contains("Şişli Çelik A.Ş.", "SCL2027000000001",
                "http://erp.test/gelen-kutusu/" + doc);

        send("POST", "/api/v1/inbox/" + doc + "/accept", null, YONETICI)
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"));
        deliver();
        assertThat(inboxOf("muhasebe@onay.test")).hasSize(1).first()
                .satisfies(m -> assertThat(m.getSubject()).startsWith("Kabul edildi: Şişli Çelik"));
    }

    @Test
    void gunluk_ozet_role_gore_gider_ayni_gun_tekrarlanmaz_kapatan_almaz() throws Exception {
        long party = customer("ML-OZET", "7123450047", "x@ozet.test");
        invoice(party, TODAY.minusDays(10));
        send("POST", "/api/v1/warehouses", Map.of("code", "ML-W1", "name", "Özet deposu"), DEPO);
        RequestPostProcessor satis = user("ml-satis-ozet", "SATIS");
        RequestPostProcessor kapatan = user("ml-satis-kapali", "SATIS");
        address(satis, "satis@ozet.test", true);
        address(kapatan, "kapali@ozet.test", false);

        notifications.sendDailySummaries(TODAY);
        notifications.sendDailySummaries(TODAY);
        deliver();

        assertThat(inboxOf("kapali@ozet.test")).isEmpty();
        List<MimeMessage> mails = inboxOf("satis@ozet.test");
        assertThat(mails).hasSize(1);
        assertThat((String) part(mails.get(0), "text/plain")).contains("Vadesi geçmiş alacak", "http://erp.test/cari/");
    }

    @Test
    void is_listesi_depo_rolune_tutar_gostermez() throws Exception {
        send("GET", "/api/v1/work-items", null, DEPO).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.amountTry)]").isEmpty())
                .andExpect(jsonPath("$.data[?(@.type == 'OVERDUE')]").isEmpty());
    }

    @Test
    void fatura_pdf_ekiyle_gider_ve_sonuc_cari_kartta_gorunur() throws Exception {
        long party = customer("ML-FAT", "7123450055", "musteri@fatura.test");
        long inv = invoice(party, TODAY.plusDays(30));
        send("POST", "/api/v1/invoices/" + inv + "/email", Map.of("to", "adres-degil"), SATIS).andExpect(status().isBadRequest());
        send("POST", "/api/v1/invoices/" + inv + "/email", Map.of("to", "musteri@fatura.test"), DEPO).andExpect(status().isForbidden());
        send("POST", "/api/v1/invoices/" + inv + "/email", Map.of("to", "musteri@fatura.test", "note", "İyi günler"), SATIS)
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.data.email.status").value("PENDING"));
        deliver();

        List<MimeMessage> mails = inboxOf("musteri@fatura.test");
        assertThat(mails).hasSize(1);
        byte[] pdf = (byte[]) part(mails.get(0), "application/pdf");
        String text = new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);
        assertThat(text).contains("ML-FAT Işıl Ticaret A.Ş.").contains("1.200,00 TL").contains("Danışmanlık hizmeti");
        send("GET", "/api/v1/parties/" + party + "/emails", null, SATIS)
                .andExpect(jsonPath("$.data[0].status").value("SENT"))
                .andExpect(jsonPath("$.data[0].kind").value("INVOICE"));

        send("POST", "/api/v1/parties/" + party + "/statement/email", Map.of("to", "musteri@fatura.test"), MUHASEBE)
                .andExpect(status().isAccepted());
        deliver();
        assertThat(inboxOf("musteri@fatura.test")).hasSize(2);
    }

    @Test
    void vade_hatirlatma_taslagi_onaysiz_gitmez_itirazli_faturaya_gonderilmez() throws Exception {
        long party = customer("ML-VADE", "7123450063", "borclu@vade.test");
        long normal = invoice(party, TODAY.minusDays(7));
        long itirazli = invoice(party, TODAY.minusDays(1));
        send("POST", "/api/v1/invoices/" + itirazli + "/dispute", Map.of("note", "Eksik mal"), MUHASEBE)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.disputeNote").value("Eksik mal"));

        reminders.prepare(TODAY);
        assertThat(reminders.prepare(TODAY)).isZero();
        deliver();
        assertThat(inboxOf("borclu@vade.test")).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from email_message where invoice_id = ?", Long.class, itirazli)).isZero();

        long draft = jdbc.queryForObject("select id from email_message where invoice_id = ?", Long.class, normal);
        send("PUT", "/api/v1/emails/" + draft, Map.of("to", "borclu@vade.test", "subject", "Hatırlatma",
                "body", "Merhaba,\n\nÖdemenizi rica ederiz."), MUHASEBE).andExpect(status().isOk());
        // Onaydan önce itiraz gelirse taslak gönderilmez, nedeniyle iptal edilir
        send("POST", "/api/v1/invoices/" + normal + "/dispute", Map.of("note", "Fiyat"), MUHASEBE).andExpect(status().isOk());
        send("POST", "/api/v1/emails/" + draft + "/approve", null, MUHASEBE).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.email.lastError", containsString("BR-24")));
        send("DELETE", "/api/v1/invoices/" + normal + "/dispute", null, MUHASEBE).andExpect(status().isOk());

        reminders.prepare(TODAY.plusDays(8));   // vadeden 15 gün sonrası
        long second = jdbc.queryForObject("select id from email_message where invoice_id = ? and status = 'DRAFT'", Long.class, normal);
        send("POST", "/api/v1/emails/" + second + "/approve", null, MUHASEBE)
                .andExpect(jsonPath("$.data.email.status").value("PENDING"));
        deliver();
        assertThat(inboxOf("borclu@vade.test")).hasSize(1);
    }

    @Test
    void sunucu_kapaliyken_is_durmaz_uc_denemeden_sonra_hata_olur_ve_yeniden_denenir() throws Exception {
        long party = customer("ML-HATA", "7123450071", "hata@hata.test");
        long inv = invoice(party, TODAY.plusDays(30));
        long mail = ((Number) JsonPath.read(body(send("POST", "/api/v1/invoices/" + inv + "/email",
                Map.of("to", "hata@hata.test"), MUHASEBE).andExpect(status().isAccepted())), "$.data.email.id")).longValue();

        JavaMailSenderImpl closed = new JavaMailSenderImpl();
        closed.setHost("127.0.0.1");
        closed.setPort(1);
        EmailDispatcher broken = new EmailDispatcher(outbox, closed, new MailProperties(null, null, "http://erp.test"), "");
        for (int i = 0; i < 3; i++) {
            jdbc.update("update email_message set next_attempt_at = now() where id = ?", mail);
            broken.dispatchDue();
        }
        send("GET", "/api/v1/emails/" + mail, null, MUHASEBE)
                .andExpect(jsonPath("$.data.email.status").value("FAILED"))
                .andExpect(jsonPath("$.data.email.attempts").value(3))
                .andExpect(jsonPath("$.data.email.lastError", containsString("Gönderilemedi")));
        assertThat(inboxOf("hata@hata.test")).isEmpty();

        send("POST", "/api/v1/emails/" + mail + "/retry", null, MUHASEBE).andExpect(status().isOk());
        deliver();
        assertThat(inboxOf("hata@hata.test")).hasSize(1);
    }

    @Test
    void yonlendirme_adresi_varsa_gercek_aliciya_gitmez_ve_iki_kopya_ayni_epostayi_gondermez() throws Exception {
        long party = customer("ML-YON", "7123450089", "gercek@musteri.test");
        long inv = invoice(party, TODAY.plusDays(30));
        for (int i = 0; i < 6; i++) {
            send("POST", "/api/v1/invoices/" + inv + "/email", Map.of("to", "gercek@musteri.test"), MUHASEBE)
                    .andExpect(status().isAccepted());
        }
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("127.0.0.1");
        sender.setPort(SMTP.getSmtp().getPort());
        EmailDispatcher redirecting = new EmailDispatcher(outbox, sender,
                new MailProperties(null, "demo@yonlendirme.test", "http://erp.test"), "");
        CompletableFuture.allOf(CompletableFuture.runAsync(redirecting::dispatchDue),
                CompletableFuture.runAsync(redirecting::dispatchDue)).join();
        while (redirecting.dispatchDue() > 0) {
            // kalanlar
        }

        assertThat(inboxOf("gercek@musteri.test")).isEmpty();
        List<MimeMessage> mails = inboxOf("demo@yonlendirme.test");
        assertThat(mails.stream().filter(m -> subject(m).contains("gercek@musteri.test"))).hasSize(6);
    }

    @Test
    void deneme_epostasi_yalnizca_kendi_adresine_ve_dakikada_bir_gider() throws Exception {
        RequestPostProcessor depo = user("ml-depo-deneme", "DEPO");
        send("POST", "/api/v1/me/notifications/test", null, depo).andExpect(jsonPath("$.data.queued").value(false));
        address(depo, "depo@deneme.test", true);
        send("POST", "/api/v1/me/notifications/test", null, depo).andExpect(jsonPath("$.data.queued").value(true));
        deliver();
        assertThat(inboxOf("depo@deneme.test")).hasSize(1).first()
                .satisfies(m -> assertThat(GreenMailUtil.getAddressList(m.getFrom())).contains("no-reply@erp.local"));
        // Müşteri e-postalarını yönetici ve muhasebe, çalışan bildirimlerini yalnızca yönetici görür
        long test = jdbc.queryForObject("select id from email_message where recipient = 'depo@deneme.test'", Long.class);
        send("GET", "/api/v1/emails/" + test, null, MUHASEBE).andExpect(status().isNotFound());
        send("GET", "/api/v1/emails/" + test, null, YONETICI).andExpect(status().isOk());
        send("GET", "/api/v1/emails", null, SATIS).andExpect(status().isForbidden());
    }

    private static String subject(MimeMessage m) {
        try {
            return m.getSubject();
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException(e);
        }
    }
}
