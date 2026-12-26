package com.sau.erp.migration;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Veri geçişi uçtan uca: doğrulama, ya hep ya hiç aktarım, mutabakat, tekrar aktarım engeli, geri alma. */
class MigrationIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor YONETICI = user("mg-yonetici", "YONETICI");
    private static final RequestPostProcessor MUHASEBE = user("mg-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor SATIS = user("mg-satis", "SATIS");
    private static final RequestPostProcessor DEPO = user("mg-depo", "DEPO");

    @Autowired
    private JdbcTemplate jdbc;

    private ResultActions upload(String entity, String csv, boolean dryRun, RequestPostProcessor as) throws Exception {
        return mvc.perform(multipart("/api/v1/migration/" + entity)
                .file(new MockMultipartFile("file", entity.toLowerCase() + ".csv", "text/csv",
                        ("﻿" + csv).getBytes(StandardCharsets.UTF_8)))
                .param("dryRun", String.valueOf(dryRun))
                .with(as));
    }

    private static long batchId(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.data.id")).longValue();
    }

    private long count(String sql, Object... args) {
        Long v = jdbc.queryForObject(sql, Long.class, args);
        return v == null ? 0 : v;
    }

    @Test
    void sablon_ve_yetkiler() throws Exception {
        mvc.perform(get("/api/v1/migration/templates/PARTY").with(MUHASEBE))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(content().string(containsString("kod;rol;tip;unvan")));
        mvc.perform(get("/api/v1/migration/entities").with(MUHASEBE))
                .andExpect(jsonPath("$.data", hasSize(5)));
        mvc.perform(get("/api/v1/migration/entities").with(SATIS)).andExpect(status().isForbidden());
        upload("PARTY", "kod;rol;tip;vkn_tckn\nX;MUSTERI;TUZEL;1\n", false, MUHASEBE).andExpect(status().isForbidden());
        upload("PARTY", "kod;rol\nX;MUSTERI\n", true, MUHASEBE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message", containsString("tip")));
    }

    @Test
    void hatali_dosya_satir_satir_raporlanir_ve_hicbir_sey_yazilmaz() throws Exception {
        String csv = """
                kod;rol;tip;unvan;ad;soyad;vkn_tckn;vade_gun;eposta
                MG-H1;Müşteri;Tüzel;Hatasız A.Ş.;;;8050100060;30;a@b.com
                MG-H2;MUSTERI;TUZEL;Kötü VKN;;;1234567891;;
                MG-H1;TEDARIKCI;TUZEL;Aynı Kod;;;8050100078;;
                MG-H4;BAYI;GERCEK;;Ali;;80501001218;-5;yanlis
                """;
        upload("PARTY", csv, false, YONETICI)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.rowCount").value(4))
                .andExpect(jsonPath("$.data.successCount").value(1))
                .andExpect(jsonPath("$.data.failureMessage", containsString("3 satırda hata")))
                .andExpect(jsonPath("$.data.errors[0].rowNo").value(3))
                .andExpect(jsonPath("$.data.errors[0].field").value("vkn_tckn"))
                .andExpect(jsonPath("$.data.errors[1].rowNo").value(4))
                .andExpect(jsonPath("$.data.errors[1].message", containsString("birden fazla")));
        String errors = mvc.perform(get("/api/v1/migration/batches").with(MUHASEBE)).andReturn().getResponse().getContentAsString();
        assertThat(errors).contains("FAILED");
        assertThat(count("select count(*) from party where code like 'MG-H%'")).isZero();
    }

    @Test
    void cari_aktarim_acilis_bakiyesi_mutabakat_ve_geri_alma() throws Exception {
        String parties = """
                kod;rol;tip;unvan;ad;soyad;vkn_tckn;para_birimi;vade_gun;risk_limiti
                MG-C1;MUSTERI;TUZEL;Geçiş Müşteri A.Ş.;;;8050100011;TL;30;"50.000,00"
                MG-C2;IKISI;GERCEK;;Ayşe;Yılmaz;80501001140;;;
                """;
        upload("PARTY", parties, true, MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("VALIDATED"))
                .andExpect(jsonPath("$.data.dryRun").value(true))
                .andExpect(jsonPath("$.data.errorCount").value(0));
        assertThat(count("select count(*) from party where code like 'MG-C%'")).isZero();

        long partyBatch = batchId(upload("PARTY", parties, false, YONETICI)
                .andExpect(jsonPath("$.data.status").value("IMPORTED"))
                .andExpect(jsonPath("$.data.sourceControlTotal").value(2.0))
                .andExpect(jsonPath("$.data.targetControlTotal").value(2.0)));
        assertThat(count("select count(*) from party where code like 'MG-C%' and migration_batch_id = ?", partyBatch)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select risk_limit from party where code = 'MG-C1'", Double.class)).isEqualTo(50000.0);

        // Aynı dosya ikinci kez aktarılamaz
        upload("PARTY", parties, false, YONETICI)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.message", containsString("#" + partyBatch)));

        String openings = """
                cari_kod;tarih;vade;borc;alacak;para_birimi;kur;aciklama
                MG-C1;31.12.2026;31.01.2027;1.500,50;;TRY;;Devir
                MG-C2;31.12.2026;;;"200,00";;;
                """;
        long openingBatch = batchId(upload("PARTY_OPENING", openings, false, YONETICI)
                .andExpect(jsonPath("$.data.status").value("IMPORTED"))
                .andExpect(jsonPath("$.data.sourceControlTotal").value(1300.5))
                .andExpect(jsonPath("$.data.targetControlTotal").value(1300.5)));
        long c1 = jdbc.queryForObject("select id from party where code = 'MG-C1'", Long.class);
        mvc.perform(get("/api/v1/parties/" + c1).with(MUHASEBE))
                .andExpect(jsonPath("$.data.balance.balance").value(1500.5));

        // İkinci açılış reddedilir
        upload("PARTY_OPENING", "cari_kod;tarih;borc\nMG-C1;01.01.2027;10\n", true, MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.errors[0].message", containsString("zaten var")));

        // Cariler açılış hareketinde kullanıldığı için önce açılış paketi geri alınmalı
        mvc.perform(post("/api/v1/migration/batches/" + partyBatch + "/rollback").with(YONETICI))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("kullanılıyor")));
        mvc.perform(post("/api/v1/migration/batches/" + openingBatch + "/rollback").with(MUHASEBE))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/migration/batches/" + openingBatch + "/rollback").with(YONETICI))
                .andExpect(jsonPath("$.data.status").value("ROLLED_BACK"));
        mvc.perform(get("/api/v1/parties/" + c1).with(MUHASEBE))
                .andExpect(jsonPath("$.data.balance.balance").value(0));
        mvc.perform(post("/api/v1/migration/batches/" + partyBatch + "/rollback").with(YONETICI))
                .andExpect(jsonPath("$.data.status").value("ROLLED_BACK"));
        assertThat(count("select count(*) from party where code like 'MG-C%'")).isZero();
        mvc.perform(post("/api/v1/migration/batches/" + partyBatch + "/rollback").with(YONETICI))
                .andExpect(status().isUnprocessableEntity());

        // Geri alınan dosya yeniden aktarılabilir
        upload("PARTY", parties, false, YONETICI).andExpect(jsonPath("$.data.status").value("IMPORTED"));
    }

    @Test
    void barkod_cakismasi_ve_belirsiz_fiyat_denemede_dogru_satirda_yakalanir() throws Exception {
        upload("PRODUCT", "kod;ad;tur;birim;kdv_orani;barkod\nMG-B1;Barkodlu;MAL;ADET;20;8690000099001\n", false, YONETICI)
                .andExpect(jsonPath("$.data.status").value("IMPORTED"));
        // Boş satır atlanır ama hata, Excel'de görünen satır numarasıyla bildirilir
        upload("PRODUCT", """
                kod;ad;tur;birim;kdv_orani;barkod;satis_fiyati
                MG-B2;Kayıtlı barkod;MAL;ADET;20;8690000099001;10

                MG-B3;Yeni barkod;MAL;ADET;20;8690000099002;10
                MG-B4;Dosyada tekrar;MAL;ADET;20;8690000099002;10
                MG-B5;Belirsiz fiyat;MAL;ADET;20;;1.500
                """, true, MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.errors", hasSize(3)))
                .andExpect(jsonPath("$.data.errors[0].rowNo").value(2))
                .andExpect(jsonPath("$.data.errors[0].message", containsString("başka bir üründe")))
                .andExpect(jsonPath("$.data.errors[1].rowNo").value(5))
                .andExpect(jsonPath("$.data.errors[1].message", containsString("birden fazla")))
                .andExpect(jsonPath("$.data.errors[2].rowNo").value(6))
                .andExpect(jsonPath("$.data.errors[2].field").value("satis_fiyati"));
    }

    @Test
    void urun_stok_ve_kasa_acilisi_kullanilmis_stok_geri_alinamaz() throws Exception {
        mvc.perform(post("/api/v1/warehouses").with(DEPO).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("code", "MG-DEPO", "name", "Geçiş Deposu")))).andExpect(status().isCreated());
        mvc.perform(post("/api/v1/treasury-accounts").with(MUHASEBE).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("code", "MG-KASA", "name", "Geçiş Kasası", "accountType", "CASH"))))
                .andExpect(status().isCreated());

        upload("PRODUCT", """
                kod;ad;tur;birim;kdv_orani;satis_fiyati;stok_takibi;min_stok
                MG-U1;Geçiş Ürünü;MAL;adet;20;"120,00";E;5
                MG-U2;Danışmanlık;HİZMET;SAAT;20;1000;;
                """, false, YONETICI)
                .andExpect(jsonPath("$.data.status").value("IMPORTED"));
        assertThat(jdbc.queryForObject("select track_stock from product where code = 'MG-U2'", Boolean.class)).isFalse();

        upload("STOCK_OPENING", "urun_kod;depo_kod;tarih;miktar\nMG-U2;MG-DEPO;31.12.2026;1\n", true, MUHASEBE)
                .andExpect(jsonPath("$.data.errors[0].message", containsString("stok takibi yok")));
        long stockBatch = batchId(upload("STOCK_OPENING",
                "urun_kod;depo_kod;tarih;miktar;birim_maliyet\nMG-U1;MG-DEPO;31.12.2026;\"10,5\";80\n", false, YONETICI)
                .andExpect(jsonPath("$.data.status").value("IMPORTED"))
                .andExpect(jsonPath("$.data.targetControlTotal").value(10.5)));

        upload("TREASURY_OPENING", "hesap_kod;tarih;tutar\nMG-KASA;31.12.2026;-100\n", true, MUHASEBE)
                .andExpect(jsonPath("$.data.errors[0].message", containsString("eksi olamaz")));
        upload("TREASURY_OPENING", "hesap_kod;tarih;tutar\nMG-KASA;31.12.2026;\"2.500,00\"\n", false, YONETICI)
                .andExpect(jsonPath("$.data.status").value("IMPORTED"))
                .andExpect(jsonPath("$.data.targetControlTotal").value(2500.0));

        // Açılış stoğundan çıkış yapılmışsa geri alma stoğu eksiye düşürür
        long product = jdbc.queryForObject("select id from product where code = 'MG-U1'", Long.class);
        long warehouse = jdbc.queryForObject("select id from warehouse where code = 'MG-DEPO'", Long.class);
        jdbc.update("insert into stock_movement (product_id, warehouse_id, movement_date, movement_type, quantity) "
                + "values (?, ?, date '2027-01-05', 'COUNT_ADJ', -8)", product, warehouse);
        mvc.perform(post("/api/v1/migration/batches/" + stockBatch + "/rollback").with(YONETICI))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("eksiye")));
        assertThat(count("select count(*) from stock_movement where migration_batch_id = ?", stockBatch)).isEqualTo(1);
    }
}
