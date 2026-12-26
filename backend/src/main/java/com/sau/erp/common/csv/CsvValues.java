package com.sau.erp.common.csv;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.regex.Pattern;

/** Eski sistem dosyalarındaki değerleri çözer: Türkçe ondalık (1.234,56), gg.aa.yyyy tarih, E/H. */
public final class CsvValues {

    private static final Locale TR = Locale.forLanguageTag("tr");
    private static final DateTimeFormatter DOTTED = DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter SLASHED = DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT);

    /** Virgülsüz "1.500": Türkçe yazımda bin beş yüz, noktalı ondalıkta bir buçuk. Tahmin edilmez. */
    private static final Pattern AMBIGUOUS = Pattern.compile("[+-]?[1-9]\\d{0,2}(\\.\\d{3})+");

    private CsvValues() {
    }

    public static BigDecimal decimal(String s) {
        if (s == null || s.isBlank()) return null;
        String v = s.replace(" ", "").replace(" ", "").replace("₺", "");
        if (v.contains(",")) {
            if (v.lastIndexOf('.') > v.indexOf(',')) {   // 1,234.56: nokta silinirse 1,23456 olurdu
                throw new IllegalArgumentException("Sayı okunamadı: '" + s + "' (örnek: 1.234,56)");
            }
            v = v.replace(".", "").replace(',', '.');
        } else if (AMBIGUOUS.matcher(v).matches()) {
            throw new IllegalArgumentException("'" + s + "' binlik mi ondalık mı belli değil; binlik ise "
                    + v.replace(".", "") + ", ondalık ise virgülle yazın");
        }
        try {
            return new BigDecimal(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Sayı okunamadı: '" + s + "' (örnek: 1.234,56)");
        }
    }

    public static LocalDate date(String s) {
        if (s == null || s.isBlank()) return null;
        String v = s.trim();
        try {
            if (v.matches("\\d{4}-\\d{2}-\\d{2}")) return LocalDate.parse(v);
            return LocalDate.parse(v, v.contains("/") ? SLASHED : DOTTED);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Tarih okunamadı: '" + s + "' (örnek: 31.12.2026)");
        }
    }

    public static Boolean bool(String s) {
        if (s == null || s.isBlank()) return null;
        return switch (key(s)) {
            case "E", "EVET", "1", "TRUE", "X" -> true;
            case "H", "HAYIR", "0", "FALSE" -> false;
            default -> throw new IllegalArgumentException("E/H bekleniyor: '" + s + "'");
        };
    }

    /** Büyük harfe çevirir ve Türkçe karakterleri sadeleştirir: "Müşteri" → "MUSTERI". */
    public static String key(String s) {
        return s.trim().toUpperCase(TR)
                .replace('Ç', 'C').replace('Ğ', 'G').replace('İ', 'I')
                .replace('Ö', 'O').replace('Ş', 'S').replace('Ü', 'U').replace(' ', '_');
    }

    /** Başlık adı normalleştirme: "Vade Gün" → "vade_gun". */
    public static String header(String s) {
        return key(s).toLowerCase(Locale.ROOT);
    }
}
