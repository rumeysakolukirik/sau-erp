package com.sau.erp.common.text;

import java.util.Locale;

/**
 * Türkçe metinlerde büyük/küçük harf duyarsız arama deseni (SQL LIKE, kaçış karakteri '!').
 * <p>
 * Sorun: Java'da Türkçe küçültme "KIRTASİYE" → "kırtasiye" verir, PostgreSQL lower() (en_US yerel ayarı)
 * ise "KIRTASIYE" → "kirtasiye". Büyük harfle kaydedilmiş unvanlar (çok yaygın) bu yüzden bulunamıyordu.
 * Çözüm: aranan metindeki i/ı/İ/I harfleri tek karakter joker ("_") yapılır; böylece veritabanındaki
 * hangi "i" biçimi olursa olsun eşleşir. Kullanıcının yazdığı %, _ ve ! karakterleri kaçışlanır.
 */
public final class SearchPatterns {

    public static final char ESCAPE = '!';

    private SearchPatterns() {
    }

    /** Boş arama için "%"; aksi halde "%...%" deseni. Sorguda: {@code lower(x) like :q escape '!'} */
    public static String contains(String q) {
        if (q == null || q.isBlank()) return "%";
        StringBuilder sb = new StringBuilder("%");
        for (char c : q.trim().toCharArray()) {
            switch (c) {
                case 'i', 'ı', 'I', 'İ' -> sb.append('_');
                case '%', '_', ESCAPE -> sb.append(ESCAPE).append(c);
                default -> sb.append(String.valueOf(c).toLowerCase(Locale.ROOT));
            }
        }
        return sb.append('%').toString();
    }
}
