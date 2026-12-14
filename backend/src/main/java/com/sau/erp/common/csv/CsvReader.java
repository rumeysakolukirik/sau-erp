package com.sau.erp.common.csv;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Basit RFC 4180 CSV okuyucu: UTF-8 (BOM'lu/BOM'suz), ayraç başlık satırından tespit edilir (";", "," veya sekme),
 * tırnaklı hücreler ve hücre içi satır sonları desteklenir. Tamamen boş satırlar atlanır.
 */
public final class CsvReader {

    private CsvReader() {
    }

    public static List<List<String>> parse(byte[] content) {
        String text = new String(content, StandardCharsets.UTF_8);
        if (text.startsWith("﻿")) text = text.substring(1);
        char sep = detectSeparator(text);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cell.append(c);
                }
            } else if (c == '"' && cell.isEmpty()) {
                quoted = true;
            } else if (c == sep) {
                row.add(cell.toString().trim());
                cell.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString().trim());
                cell.setLength(0);
                addRow(rows, row);
                row = new ArrayList<>();
            } else {
                cell.append(c);
            }
        }
        if (!cell.isEmpty() || !row.isEmpty()) {
            row.add(cell.toString().trim());
            addRow(rows, row);
        }
        return rows;
    }

    private static void addRow(List<List<String>> rows, List<String> row) {
        if (row.stream().anyMatch(s -> !s.isEmpty())) rows.add(row);
    }

    static char detectSeparator(String text) {
        int end = text.indexOf('\n');
        String header = end < 0 ? text : text.substring(0, end);
        long semi = header.chars().filter(ch -> ch == ';').count();
        long comma = header.chars().filter(ch -> ch == ',').count();
        long tab = header.chars().filter(ch -> ch == '\t').count();
        if (tab > semi && tab > comma) return '\t';
        return comma > semi ? ',' : ';';
    }
}
