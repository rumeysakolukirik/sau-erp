package com.sau.erp.common.csv;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsvTest {

    @Test
    void yazici_turkce_excel_bicimi_ve_kacis() {
        String s = new CsvWriter()
                .row("Ad", "Tutar", "Tarih")
                .row("A; B", new BigDecimal("1234.50"), LocalDate.of(2026, 12, 31))
                .row("=HYPERLINK(\"x\")", "-5", "\"tırnak\"")
                .toString();
        assertThat(s).startsWith("﻿Ad;Tutar;Tarih\r\n");
        assertThat(s).contains("\"A; B\";1234,50;31.12.2026\r\n");
        assertThat(s).contains("\"'=HYPERLINK(\"\"x\"\")\";-5;\"\"\"tırnak\"\"\"");
    }

    @Test
    void okuyucu_ayraci_bulur_tirnak_ve_satir_sonlarini_cozer() {
        byte[] semi = "﻿kod;ad\r\nA1;\"Kırtasiye; Ltd\"\r\n\r\nA2;\"çok\nsatır\"\n".getBytes(StandardCharsets.UTF_8);
        assertThat(CsvReader.parse(semi)).containsExactly(
                List.of("kod", "ad"), List.of("A1", "Kırtasiye; Ltd"), List.of("A2", "çok\nsatır"));

        byte[] comma = "kod,ad\nB1,\"Ali \"\"Usta\"\"\"".getBytes(StandardCharsets.UTF_8);
        assertThat(CsvReader.parse(comma)).containsExactly(List.of("kod", "ad"), List.of("B1", "Ali \"Usta\""));
    }

    @Test
    void yazilan_dosya_geri_okunur() {
        byte[] bytes = new CsvWriter().row("a", "b").row("x;y", "z").row("boş", null).bytes();
        assertThat(CsvReader.parse(bytes)).containsExactly(List.of("a", "b"), List.of("x;y", "z"), List.of("boş", ""));
    }
}
