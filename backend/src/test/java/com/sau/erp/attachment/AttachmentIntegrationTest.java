package com.sau.erp.attachment;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Dosya yükleme / indirme (fatura PDF, UBL XML, tarama): içerik imzası, güvenli sunum başlıkları,
 * dosya adı temizliği ve roller. Bkz. docs/hikayeler/2026-12-23-dosya-yukleme-testleri.md
 */
class AttachmentIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("at-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor YONETICI = user("at-yonetici", "YONETICI");
    private static final RequestPostProcessor DEPO = user("at-depo", "DEPO");
    private static final RequestPostProcessor SATIS = user("at-satis", "SATIS");

    private static final byte[] PDF = "%PDF-1.7\n1 0 obj << >> endobj\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 0};
    private static final byte[] HTML = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);

    private static MockMultipartFile file(String name, String type, byte[] bytes) {
        return new MockMultipartFile("file", name, type, bytes);
    }

    private ResultActions upload(MockMultipartFile f, RequestPostProcessor as) throws Exception {
        return mvc.perform(multipart("/api/v1/attachments").file(f).with(as));
    }

    private long uploadId(MockMultipartFile f, RequestPostProcessor as) throws Exception {
        String body = upload(f, as).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    @Test
    void pdf_yuklenir_ozet_hesaplanir_ve_guvenli_basliklarla_indirilir() throws Exception {
        String body = upload(file("fatura.pdf", "application/pdf", PDF), MUHASEBE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.fileName").value("fatura.pdf"))
                .andExpect(jsonPath("$.data.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.data.sizeBytes").value(PDF.length))
                .andExpect(jsonPath("$.data.sha256").value(sha256(PDF)))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.data.id")).longValue();

        byte[] downloaded = mvc.perform(get("/api/v1/attachments/" + id).with(DEPO))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")))
                .andExpect(header().string("Content-Security-Policy", containsString("sandbox")))
                .andExpect(header().string("Content-Disposition", startsWith("inline")))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(downloaded).isEqualTo(PDF);
    }

    @Test
    void xml_duz_metin_olarak_sunulur_bom_ve_bosluk_kabul_edilir() throws Exception {
        byte[] xml = ("\uFEFF  \n<?xml version=\"1.0\"?><Invoice><script>x</script></Invoice>")
                .getBytes(StandardCharsets.UTF_8);
        long id = uploadId(file("e-fatura.xml", "application/xml", xml), YONETICI);

        mvc.perform(get("/api/v1/attachments/" + id).with(MUHASEBE))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", startsWith("text/plain")))
                .andExpect(header().string("Content-Security-Policy", containsString("sandbox")));
    }

    @Test
    void dosya_adindan_klasor_yolu_atilir_turkce_ad_korunur() throws Exception {
        upload(file("../../etc/passwd.pdf", "application/pdf", PDF), MUHASEBE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.fileName").value("passwd.pdf"));

        long id = uploadId(file("Şubat İrsaliyesi.png", "image/png", PNG), MUHASEBE);
        mvc.perform(get("/api/v1/attachments/" + id).with(MUHASEBE))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("Content-Disposition", containsString("filename*=UTF-8''")));
    }

    @Test
    void tur_buyuk_harfle_bildirilse_de_kabul_edilir() throws Exception {
        upload(file("tarama.pdf", "APPLICATION/PDF", PDF), MUHASEBE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.contentType").value("application/pdf"));
    }

    @Test
    void pdf_adiyla_html_yuklenemez() throws Exception {
        upload(file("fatura.pdf", "application/pdf", HTML), MUHASEBE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details[0].field").value("file"))
                .andExpect(jsonPath("$.error.details[0].message", containsString("uyuşmuyor")));
        upload(file("resim.png", "image/png", PDF), MUHASEBE)
                .andExpect(status().isBadRequest());
        upload(file("foto.jpg", "image/jpeg", PNG), MUHASEBE)
                .andExpect(status().isBadRequest());
    }

    @Test
    void izin_verilmeyen_tur_bos_dosya_ve_eksik_alan_reddedilir() throws Exception {
        upload(file("sayfa.html", "text/html", HTML), MUHASEBE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message", containsString("İzin verilen türler")));
        upload(file("bos.pdf", "application/pdf", new byte[0]), MUHASEBE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message").value("Dosya seçilmedi"));
        // "file" alanı hiç yok: 500 değil, anlaşılır 400
        mvc.perform(multipart("/api/v1/attachments")
                        .file(new MockMultipartFile("baska", "a.pdf", "application/pdf", PDF)).with(MUHASEBE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("BAD_REQUEST"));
    }

    @Test
    void yetkiler_ve_olmayan_dosya() throws Exception {
        long id = uploadId(file("yetki.pdf", "application/pdf", PDF), MUHASEBE);

        upload(file("x.pdf", "application/pdf", PDF), SATIS).andExpect(status().isForbidden());
        upload(file("x.pdf", "application/pdf", PDF), DEPO).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/attachments/" + id).with(SATIS)).andExpect(status().isForbidden());
        mvc.perform(multipart("/api/v1/attachments").file(file("x.pdf", "application/pdf", PDF)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/attachments/" + id)).andExpect(status().isUnauthorized());

        mvc.perform(get("/api/v1/attachments/999999999").with(MUHASEBE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }
}
