package com.sau.erp.inbox;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Fatura kabul uçtan uca: gelen kutusu, kontroller, onay limiti, kabul/ret, alış faturasına aktarım. */
class InboxIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("ib-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor YONETICI = user("ib-yonetici", "YONETICI");
    private static final RequestPostProcessor DEPO = user("ib-depo", "DEPO");
    private static final AtomicInteger SEQ = new AtomicInteger();

    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");

    private int n;
    private long warehouse;
    private long product;
    private String productCode;

    @BeforeEach
    void setUp() throws Exception {
        n = SEQ.incrementAndGet();
        String units = body(mvc.perform(get("/api/v1/definitions/units").with(DEPO)));
        long adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        String vats = body(mvc.perform(get("/api/v1/definitions/vat-rates").with(DEPO)));
        long kdv20 = ((Number) JsonPath.<List<Object>>read(vats, "$.data[?(@.name == 'KDV %20')].id").get(0)).longValue();
        warehouse = id(post("/api/v1/warehouses", Map.of("code", "IB-W" + n, "name", "Gelen depo " + n), DEPO));
        productCode = "IB-P" + n;
        product = id(post("/api/v1/products", Map.of("code", productCode, "name", "Gelen ürün " + n,
                "productType", "GOODS", "unitId", adet, "vatRateId", kdv20), DEPO));
    }

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r), "$.data.id")).longValue();
    }

    private long supplier(String vkn) throws Exception {
        return id(post("/api/v1/parties", Map.of("code", "IB-T" + n + "-" + vkn.substring(0, 4), "partyRole", "SUPPLIER",
                "legalType", "CORPORATE", "title", "Tedarikçi " + vkn, "taxId", vkn), MUHASEBE)
                .andExpect(status().isCreated()));
    }

    private ResultActions receive(String xml) throws Exception {
        return post("/api/v1/inbox/e-invoices", Map.of("xml", xml), MUHASEBE);
    }

    private double stock() throws Exception {
        List<Number> q = JsonPath.read(body(mvc.perform(get("/api/v1/stock/balances?productId=" + product
                + "&warehouseId=" + warehouse).with(DEPO))), "$.data[*].quantity");
        return q.isEmpty() ? 0 : q.get(0).doubleValue();
    }

    @Test
    void ticari_efatura_alinir_eslesir_kabul_edilir_ve_alis_faturasina_aktarilir() throws Exception {
        long party = supplier("2718281825");
        String xml = UblTestDocuments.incoming("2718281825", "Tedarik A.Ş.", "TED2027000000" + (100 + n),
                InvoiceProfile.TICARIFATURA, productCode, "3", "100");

        long doc = id(receive(xml)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.data.partyId").value((int) party))
                .andExpect(jsonPath("$.data.lines[0].matchedProductId").value((int) product))
                .andExpect(jsonPath("$.data.payableAmount").value(360.0))
                .andExpect(jsonPath("$.data.responseDeadline").value(LocalDate.now(TR).plusDays(8).toString()))
                .andExpect(jsonPath("$.data.checks[?(@.code == 'PARTY_MATCH')].result").value("PASS"))
                .andExpect(jsonPath("$.data.checks[?(@.code == 'DUPLICATE')].result").value("PASS"))
                .andExpect(jsonPath("$.data.checks[?(@.code == 'TOTALS')].result").value("PASS"))
                .andExpect(jsonPath("$.data.checks[?(@.code == 'VAT_CALC')].result").value("PASS"))
                .andExpect(jsonPath("$.data.checks[?(@.code == 'DEADLINE')].result").value("PASS")));

        // Aynı ETTN ikinci kez alınamaz
        receive(xml).andExpect(status().isConflict());

        // DEPO görür ama karar veremez
        mvc.perform(get("/api/v1/inbox/" + doc).with(DEPO)).andExpect(status().isOk());
        post("/api/v1/inbox/" + doc + "/accept", null, DEPO).andExpect(status().isForbidden());

        post("/api/v1/inbox/" + doc + "/accept", null, MUHASEBE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.responseSentAt", notNullValue()));

        // Stok girişi için depo zorunlu
        post("/api/v1/inbox/" + doc + "/register", Map.of(), MUHASEBE).andExpect(status().isBadRequest());
        post("/api/v1/inbox/" + doc + "/register", Map.of("warehouseId", warehouse), MUHASEBE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REGISTERED"))
                .andExpect(jsonPath("$.data.purchaseInvoiceNo").value("TED2027000000" + (100 + n)));

        assertThat(stock()).isEqualTo(3.0);
        mvc.perform(get("/api/v1/parties/" + party).with(MUHASEBE))
                .andExpect(jsonPath("$.data.balance.balance").value(-360.0));

        // Aynı tedarikçiden aynı numara (farklı ETTN) mükerrer
        String again = UblTestDocuments.incoming("2718281825", "Tedarik A.Ş.", "TED2027000000" + (100 + n),
                InvoiceProfile.TEMELFATURA, productCode, "3", "100");
        receive(again).andExpect(jsonPath("$.data.checks[?(@.code == 'DUPLICATE')].result").value("FAIL"));
    }

    /**
     * İade faturasını malı geri gönderen alıcı keser: bize gelen IADE, sattığımız malın dönüşüdür. Cariye alacak yazılır
     * (bize olan borcu azalır) ve mal depoya girer.
     */
    @Test
    void gelen_iade_faturasi_cariye_alacak_ve_stoga_giris_yazar() throws Exception {
        long party = id(post("/api/v1/parties", Map.of("code", "IB-I" + n, "partyRole", "BOTH", "legalType", "CORPORATE",
                "title", "İade Eden Ltd.", "taxId", "3710080067"), MUHASEBE).andExpect(status().isCreated()));
        String xml = UblTestDocuments.incoming("3710080067", "İade Eden Ltd.", "IAD2027000000001",
                InvoiceProfile.TEMELFATURA, productCode, "2", "100")
                .replace(">SATIS</cbc:InvoiceTypeCode>", ">IADE</cbc:InvoiceTypeCode>");
        long doc = id(receive(xml).andExpect(status().isCreated()).andExpect(jsonPath("$.data.invoiceType").value("IADE")));
        post("/api/v1/inbox/" + doc + "/accept", null, MUHASEBE).andExpect(status().isOk());
        post("/api/v1/inbox/" + doc + "/register", Map.of("warehouseId", warehouse), MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("REGISTERED"));

        mvc.perform(get("/api/v1/parties/" + party).with(MUHASEBE))
                .andExpect(jsonPath("$.data.balance.balance").value(-240.0));
        assertThat(stock()).isEqualTo(2.0);
    }

    @Test
    void bilinmeyen_gonderen_kabul_edilemez_tedarikci_eslestirilince_kabul_edilir() throws Exception {
        String xml = UblTestDocuments.incoming("1618033985", "Yeni Tedarikçi Ltd.", "YNT2027000000001",
                InvoiceProfile.TEMELFATURA, "BILINMEYEN-KOD", "1", "500");
        long doc = id(receive(xml)
                .andExpect(jsonPath("$.data.partyId").doesNotExist())
                .andExpect(jsonPath("$.data.checks[?(@.code == 'PARTY_MATCH')].result").value("FAIL"))
                .andExpect(jsonPath("$.data.checks[?(@.code == 'PRODUCT_MATCH')].result").value("WARN")));

        post("/api/v1/inbox/" + doc + "/accept", null, MUHASEBE)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("tedarikçi kartı")));

        long party = supplier("1618033985");
        post("/api/v1/inbox/" + doc + "/match-party", Map.of("id", party), MUHASEBE)
                .andExpect(jsonPath("$.data.checks[?(@.code == 'PARTY_MATCH')].result").value("PASS"));
        post("/api/v1/inbox/" + doc + "/lines/" + JsonPath.read(body(mvc.perform(get("/api/v1/inbox/" + doc).with(MUHASEBE))),
                "$.data.lines[0].id") + "/match-product", Map.of("id", product), MUHASEBE)
                .andExpect(jsonPath("$.data.checks[?(@.code == 'PRODUCT_MATCH')].result").value("PASS"));
        post("/api/v1/inbox/" + doc + "/accept", null, MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.responseSentAt").doesNotExist());   // temel senaryoda yanıt yok

        // Mal irsaliye ile girmişse fatura stok girişi yapmaz
        post("/api/v1/inbox/" + doc + "/register", Map.of("receiveStock", false), MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("REGISTERED"));
        assertThat(stock()).isEqualTo(0.0);
    }

    @Test
    void onay_limiti_ustu_belge_yonetici_onayina_gider() throws Exception {
        supplier("1414213560");
        String xml = UblTestDocuments.incoming("1414213560", "Büyük Tedarik A.Ş.", "BYK2027000000001",
                InvoiceProfile.TEMELFATURA, productCode, "1", "60000");   // 72.000 TL > 50.000
        long doc = id(receive(xml).andExpect(jsonPath("$.data.approvalRequired").value(true)));

        post("/api/v1/inbox/" + doc + "/accept", null, MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("PENDING_APPROVAL"));
        post("/api/v1/inbox/" + doc + "/accept", null, MUHASEBE).andExpect(status().isForbidden());
        post("/api/v1/inbox/" + doc + "/reject", Map.of("reason", "x"), MUHASEBE).andExpect(status().isForbidden());

        post("/api/v1/inbox/" + doc + "/accept", null, YONETICI)
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.decidedByName").value("ib-yonetici"));
    }

    @Test
    void ret_gerekce_ister_ve_ticari_faturada_yanit_gonderir() throws Exception {
        supplier("1732050806");
        long doc = id(receive(UblTestDocuments.incoming("1732050806", "Ret Tedarik", "RET2027000000001",
                InvoiceProfile.TICARIFATURA, productCode, "2", "10")));

        post("/api/v1/inbox/" + doc + "/reject", Map.of("reason", " "), MUHASEBE).andExpect(status().isBadRequest());
        post("/api/v1/inbox/" + doc + "/reject", Map.of("reason", "Sipariş edilmedi"), MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.rejectReason").value("Sipariş edilmedi"))
                .andExpect(jsonPath("$.data.responseSentAt", notNullValue()));
        post("/api/v1/inbox/" + doc + "/register", Map.of("warehouseId", warehouse), MUHASEBE)
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void temel_fatura_reddi_sistem_disi_itiraz_bilgisi_ister() throws Exception {
        supplier("7123450098");
        long doc = id(receive(UblTestDocuments.incoming("7123450098", "Temel Tedarik", "TML2027000000001",
                InvoiceProfile.TEMELFATURA, productCode, "2", "10")));

        post("/api/v1/inbox/" + doc + "/reject", Map.of("reason", "Mal gelmedi"), MUHASEBE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[*].field", org.hamcrest.Matchers.containsInAnyOrder(
                        "objectionMethod", "objectionReference", "objectionDate")));
        String today = LocalDate.now(TR).toString();
        post("/api/v1/inbox/" + doc + "/reject", Map.of("reason", "Mal gelmedi", "objectionMethod", "KEP",
                "objectionReference", "KEP-2026-17", "objectionDate", today), MUHASEBE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.objectionMethod").value("KEP"))
                .andExpect(jsonPath("$.data.objectionDate").value(today))
                .andExpect(jsonPath("$.data.responseSentAt").doesNotExist());   // sistemden ret yanıtı gitmez
    }

    @Test
    void kagit_fatura_dosya_ekiyle_girilir_ve_ayni_numara_mukerrer_isaretlenir() throws Exception {
        supplier("2236067972");
        String upload = body(mvc.perform(multipart("/api/v1/attachments")
                        .file(new MockMultipartFile("file", "fatura.pdf", "application/pdf", "%PDF-1.4 test".getBytes()))
                        .with(MUHASEBE))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.sha256").isString()));
        long attachment = ((Number) JsonPath.read(upload, "$.data.id")).longValue();

        mvc.perform(multipart("/api/v1/attachments")
                        .file(new MockMultipartFile("file", "virus.exe", "application/octet-stream", new byte[]{1}))
                        .with(MUHASEBE))
                .andExpect(status().isBadRequest());
        // Türü PDF bildirilen ama içeriği HTML olan dosya reddedilir
        mvc.perform(multipart("/api/v1/attachments")
                        .file(new MockMultipartFile("file", "fatura.pdf", "application/pdf",
                                "<html><script>alert(1)</script>".getBytes()))
                        .with(MUHASEBE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message", org.hamcrest.Matchers.containsString("uyuşmuyor")));
        // XML düz metin ve betik kapalı (CSP) sunulur
        String xmlUpload = body(mvc.perform(multipart("/api/v1/attachments")
                        .file(new MockMultipartFile("file", "e-fatura.xml", "application/xml",
                                "\uFEFF<?xml version=\"1.0\"?><Invoice/>".getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                        .with(MUHASEBE))
                .andExpect(status().isCreated()));
        mvc.perform(get("/api/v1/attachments/" + JsonPath.read(xmlUpload, "$.data.id")).with(MUHASEBE))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Content-Type", org.hamcrest.Matchers.startsWith("text/plain")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Content-Security-Policy", org.hamcrest.Matchers.containsString("sandbox")));

        Map<String, Object> paper = new HashMap<>(Map.of("source", "PAPER", "senderTaxId", "2236067972",
                "invoiceNo", "KGT-001", "issueDate", LocalDate.now(TR).toString(), "attachmentId", attachment,
                "lines", List.of(Map.of("description", "Kırtasiye", "quantity", 4, "unitPrice", 25, "vatRate", 20))));
        long doc = id(post("/api/v1/inbox", paper, MUHASEBE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.taxExclusiveAmount").value(100.0))
                .andExpect(jsonPath("$.data.vatTotal").value(20.0))
                .andExpect(jsonPath("$.data.payableAmount").value(120.0))
                .andExpect(jsonPath("$.data.attachmentName").value("fatura.pdf"))
                .andExpect(jsonPath("$.data.checks[?(@.code == 'DUPLICATE')].result").value("PASS")));

        post("/api/v1/inbox", paper, MUHASEBE)
                .andExpect(jsonPath("$.data.checks[?(@.code == 'DUPLICATE')].result").value("FAIL"));

        mvc.perform(get("/api/v1/attachments/" + attachment).with(DEPO))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().bytes("%PDF-1.4 test".getBytes()));

        // Geçersiz VKN
        paper.put("senderTaxId", "1234567891");
        post("/api/v1/inbox", paper, MUHASEBE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("senderTaxId"));
        assertThat(doc).isPositive();
    }

    @Test
    void suresi_dolan_ticari_fatura_otomatik_kabul_edilir_ve_xxe_reddedilir() throws Exception {
        supplier("5772156640");
        long doc = id(receive(UblTestDocuments.incoming("5772156640", "Süre Tedarik", "SRE2027000000001",
                InvoiceProfile.TICARIFATURA, productCode, "1", "10")));

        post("/api/v1/inbox/auto-accept-expired?asOf=" + LocalDate.now(TR).plusDays(9), null, MUHASEBE)
                .andExpect(status().isForbidden());
        post("/api/v1/inbox/auto-accept-expired?asOf=" + LocalDate.now(TR).plusDays(9), null, YONETICI)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.incoming").isNumber());
        mvc.perform(get("/api/v1/inbox/" + doc).with(MUHASEBE))
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"));

        receive("<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><Invoice>&e;</Invoice>")
                .andExpect(status().isBadRequest());
    }

    /** Hata avı 2026-12-18: elle girilen belgede VKN düzeltilince eski cari eşleşmesi kalıyordu. */
    @Test
    void elle_girilen_belge_duzeltilince_cari_ve_urun_yeniden_eslesir() throws Exception {
        long first = supplier("3010299950");
        long second = supplier("4669201605");
        Map<String, Object> mail = new HashMap<>(Map.of("source", "EMAIL", "senderTaxId", "3010299950",
                "invoiceNo", "DZT-" + n, "issueDate", LocalDate.now(TR).toString(),
                "lines", List.of(Map.of("description", "Malzeme", "sellerItemCode", productCode,
                        "quantity", 2, "unitPrice", 50, "vatRate", 20))));
        long doc = id(post("/api/v1/inbox", mail, MUHASEBE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.partyId").value((int) first))
                .andExpect(jsonPath("$.data.lines[0].matchedProductId").value((int) product)));

        // VKN yanlış girilmişti: doğru tedarikçiye düzeltilir → cari ve ürün yeniden eşleşir
        mail.put("senderTaxId", "4669201605");
        mvc.perform(MockMvcRequestBuilders.put("/api/v1/inbox/" + doc).with(MUHASEBE)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(mail)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.senderTaxId").value("4669201605"))
                .andExpect(jsonPath("$.data.partyId").value((int) second))
                .andExpect(jsonPath("$.data.lines[0].matchedProductId").value((int) product))
                .andExpect(jsonPath("$.data.checks[?(@.code == 'PARTY_MATCH')].result").value("PASS"))
                .andExpect(jsonPath("$.data.checks[?(@.code == 'PRODUCT_MATCH')].result").value("PASS"));

        // Kayıtlı carisi olmayan VKN'ye düzeltilirse eşleşme kalkar ve kabul engellenir
        mail.put("senderTaxId", "4839000009");
        mvc.perform(MockMvcRequestBuilders.put("/api/v1/inbox/" + doc).with(MUHASEBE)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(mail)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.partyId").doesNotExist())
                .andExpect(jsonPath("$.data.checks[?(@.code == 'PARTY_MATCH')].result").value("FAIL"));
        post("/api/v1/inbox/" + doc + "/accept", null, MUHASEBE).andExpect(status().isUnprocessableEntity());
    }

    /** Hata avı 2026-12-18: karar verilmiş belgenin kontrolleri yeniden yazılabiliyordu. */
    @Test
    void karar_verilmis_belgede_kontroller_yeniden_calistirilamaz() throws Exception {
        supplier("6626070152");
        long doc = id(receive(UblTestDocuments.incoming("6626070152", "Kapalı Tedarik", "KPL2027000000" + (100 + n),
                InvoiceProfile.TICARIFATURA, productCode, "1", "10")));
        post("/api/v1/inbox/" + doc + "/recheck", null, MUHASEBE).andExpect(status().isOk());
        post("/api/v1/inbox/" + doc + "/reject", Map.of("reason", "Sipariş edilmedi"), MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        post("/api/v1/inbox/" + doc + "/recheck", null, MUHASEBE)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("değiştirilemez")));
    }
}
