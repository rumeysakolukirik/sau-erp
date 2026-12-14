package com.sau.erp.common.csv;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Türkçe Excel ile doğrudan açılan CSV: UTF-8 BOM, ";" ayraç, virgüllü ondalık, gg.aa.yyyy tarih.
 * Hücrelerdeki ";", tırnak ve satır sonları kaçışlanır; "=", "+", "-", "@" ile başlayan metinler
 * formül olarak çalışmasın diye başına ' eklenir (CSV enjeksiyonu).
 */
public final class CsvWriter {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private final StringBuilder sb = new StringBuilder("﻿");

    public CsvWriter row(Object... cells) {
        return row(java.util.Arrays.asList(cells));   // List.of null hücreleri kabul etmez
    }

    public CsvWriter row(List<?> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) sb.append(';');
            sb.append(cell(cells.get(i)));
        }
        sb.append("\r\n");
        return this;
    }

    public byte[] bytes() {
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String toString() {
        return sb.toString();
    }

    static String cell(Object v) {
        if (v == null) return "";
        if (v instanceof BigDecimal d) return d.toPlainString().replace('.', ',');
        if (v instanceof Double d) return BigDecimal.valueOf(d).toPlainString().replace('.', ',');
        if (v instanceof LocalDate d) return d.format(DATE);
        String s = v.toString();
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !s.matches("-?\\d+([.,]\\d+)?")) {
            s = "'" + s;
        }
        if (s.contains(";") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
