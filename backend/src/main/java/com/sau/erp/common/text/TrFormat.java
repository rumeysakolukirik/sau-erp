package com.sau.erp.common.text;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** E-posta ve PDF'te Türkçe sayı ve tarih biçimi (1.234,56 TL · 23.12.2026). */
public final class TrFormat {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DecimalFormatSymbols SYMBOLS = symbols();

    private TrFormat() {
    }

    public static String date(LocalDate d) {
        return d == null ? "-" : d.format(DATE);
    }

    public static String amount(BigDecimal v) {
        return new DecimalFormat("#,##0.00", SYMBOLS).format((v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP));
    }

    /** Miktar: gereksiz ondalık sıfırlar yazılmaz. */
    public static String quantity(BigDecimal v) {
        return new DecimalFormat("#,##0.####", SYMBOLS).format(v == null ? BigDecimal.ZERO : v);
    }

    /** Birim fiyat: en az iki, en çok dört ondalık. */
    public static String unitPrice(BigDecimal v) {
        return new DecimalFormat("#,##0.00##", SYMBOLS).format(v == null ? BigDecimal.ZERO : v);
    }

    public static String money(BigDecimal v, String currency) {
        return amount(v) + " " + (currency == null || "TRY".equals(currency) ? "TL" : currency);
    }

    private static DecimalFormatSymbols symbols() {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.ROOT);
        s.setGroupingSeparator('.');
        s.setDecimalSeparator(',');
        return s;
    }
}
