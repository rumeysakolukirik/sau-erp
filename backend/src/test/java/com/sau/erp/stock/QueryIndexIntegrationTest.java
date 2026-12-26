package com.sau.erp.stock;

import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V7 indeksleri (günlük iyileştirme 2026-12-21): indeksler var mı ve sorgu planı onları kullanıyor mu?
 * Test verisi az olduğu için planlayıcı normalde tablo taramasını seçer; plan kontrolünde
 * {@code enable_seqscan} aynı bağlantıda geçici olarak kapatılır, böylece "uygun indeks var mı" sorusu sınanır.
 */
class QueryIndexIntegrationTest extends IntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void v7_indeksleri_olusturulmus() {
        List<String> names = jdbc.queryForList(
                "select indexname from pg_indexes where schemaname = current_schema() and indexname like 'ix_%'",
                String.class);
        assertThat(names).contains("ix_stock_mov_wh_date", "ix_stock_mov_despatch_line",
                "ix_stock_mov_invoice_line", "ix_despatch_date");
    }

    @Test
    void depo_hareket_gecmisi_depo_indeksini_kullanir() {
        assertThat(plan("select id from stock_movement where warehouse_id = 1 "
                + "order by movement_date desc, id desc limit 50"))
                .contains("ix_stock_mov_wh_date");
    }

    @Test
    void irsaliye_ve_fatura_iptalindeki_ters_kayit_aramasi_indeks_kullanir() {
        assertThat(plan("select id from stock_movement where despatch_line_id = 1 and reversal_of_id is null"))
                .contains("ix_stock_mov_despatch_line");
        assertThat(plan("select id from stock_movement where invoice_line_id = 1 and reversal_of_id is null"))
                .contains("ix_stock_mov_invoice_line");
    }

    @Test
    void irsaliye_listesi_tarih_siralamasi_indeksle_yapilir() {
        assertThat(plan("select id from despatch order by despatch_date desc, id desc limit 20"))
                .contains("ix_despatch_date");
    }

    /** EXPLAIN çıktısını tek metin olarak döner; tablo taraması aynı bağlantıda geçici olarak kapatılır. */
    private String plan(String sql) {
        return jdbc.execute((ConnectionCallback<String>) con -> {
            List<String> lines = new ArrayList<>();
            try (Statement st = con.createStatement()) {
                st.execute("set enable_seqscan = off");
                try (ResultSet rs = st.executeQuery("explain " + sql)) {
                    while (rs.next()) {
                        lines.add(rs.getString(1));
                    }
                } finally {
                    st.execute("reset enable_seqscan");
                }
            }
            return String.join("\n", lines);
        });
    }
}
