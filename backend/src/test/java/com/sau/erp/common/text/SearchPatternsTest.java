package com.sau.erp.common.text;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SearchPatternsTest {

    @Test
    void turkce_i_harfleri_joker_olur() {
        assertThat(SearchPatterns.contains("Kırtasiye")).isEqualTo("%k_rtas_ye%");
        assertThat(SearchPatterns.contains("KIRTASİYE")).isEqualTo("%k_rtas_ye%");
        assertThat(SearchPatterns.contains("  Şeker Ürün ")).isEqualTo("%şeker ürün%");
    }

    @Test
    void joker_karakterleri_kacislanir_bos_arama_hepsi() {
        assertThat(SearchPatterns.contains("%50_!")).isEqualTo("%!%50!_!!%");
        assertThat(SearchPatterns.contains(" ")).isEqualTo("%");
        assertThat(SearchPatterns.contains(null)).isEqualTo("%");
    }
}
