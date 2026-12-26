package com.sau.erp.common.parameter;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** Parametre değerini türüne ve aralığına göre denetler ve tek biçime getirir (PRM-01). */
final class ParameterValueValidator {

    private ParameterValueValidator() {
    }

    /** Geçerliyse kaydedilecek biçimi döner; değilse kullanıcıya gösterilecek mesajla IllegalArgumentException. */
    static String normalize(String type, String raw, BigDecimal min, BigDecimal max, List<String> choices) {
        String v = raw.trim();
        return switch (type) {
            case "BOOLEAN" -> {
                if (!v.equals("true") && !v.equals("false")) {
                    throw new IllegalArgumentException("Evet veya Hayır seçilmelidir");
                }
                yield v;
            }
            case "INTEGER" -> String.valueOf(integer(v, min, max));
            case "DECIMAL" -> {
                BigDecimal d;
                try {
                    d = new BigDecimal(v);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Sayı girilmelidir");
                }
                if (d.scale() > 2) {
                    throw new IllegalArgumentException("En fazla 2 ondalık basamak girilebilir");
                }
                range(d, min, max);
                yield d.toPlainString();
            }
            case "CHOICE" -> {
                if (!choices.contains(v)) {
                    throw new IllegalArgumentException("Şunlardan biri olmalıdır: " + String.join(", ", choices));
                }
                yield v;
            }
            case "PREFIX" -> {
                if (!v.matches("[A-Z0-9]{3}")) {
                    throw new IllegalArgumentException("3 karakter olmalı; yalnızca A-Z ve 0-9 kullanılabilir");
                }
                yield v;
            }
            case "DAY_LIST" -> Arrays.stream(v.split(",")).map(s -> integer(s.trim(), min, max)).distinct().sorted()
                    .map(String::valueOf).collect(Collectors.joining(","));
            default -> throw new IllegalStateException("Bilinmeyen parametre türü: " + type);
        };
    }

    private static int integer(String v, BigDecimal min, BigDecimal max) {
        int i;
        try {
            i = Integer.parseInt(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Tam sayı girilmelidir");
        }
        range(BigDecimal.valueOf(i), min, max);
        return i;
    }

    private static void range(BigDecimal v, BigDecimal min, BigDecimal max) {
        if ((min != null && v.compareTo(min) < 0) || (max != null && v.compareTo(max) > 0)) {
            throw new IllegalArgumentException("Değer " + plain(min) + " ile " + plain(max) + " arasında olmalıdır");
        }
    }

    private static String plain(BigDecimal v) {
        return v == null ? "-" : v.stripTrailingZeros().toPlainString();
    }
}
