package com.sau.erp.radar;

import com.sau.erp.common.security.Roles;

/** Kaçak Radarı kuralları. KR-05 satın alma siparişini, KR-09 iskonto onayını gerektirdiği için henüz yok. */
public enum RadarRule {

    KR_01("KR-01", "Faturalanmamış irsaliye", Category.AT_RISK, Roles.MUHASEBE,
            "İrsaliyeden fatura taslağı hazırlayın ve onaylayın."),
    KR_02("KR-02", "Sessiz zam", Category.LOSS, Roles.MUHASEBE,
            "Tedarikçiden fiyat farkının nedenini isteyin; anlaşma yoksa fiyat farkı faturası talep edin."),
    KR_03("KR-03", "Zararına satış", Category.LOSS, Roles.YONETICI,
            "Satış fiyatını güncelleyin; bilerek yapıldıysa nedenini yazıp çözüldü sayın."),
    KR_04("KR-04", "Benzer mükerrer fatura", Category.AT_RISK, Roles.MUHASEBE,
            "İki faturayı karşılaştırın; aynı alışsa ödemeden önce birini reddedin veya iade isteyin."),
    KR_06("KR-06", "Unutulan alacak", Category.AT_RISK, Roles.MUHASEBE,
            "Müşteriyi arayın veya vade hatırlatması gönderin."),
    KR_07("KR-07", "Boşta tahsilat", Category.AT_RISK, Roles.MUHASEBE,
            "Tahsilatı ilgili faturaya kapatın; önden alınan paraysa avans olarak işaretleyin."),
    KR_08("KR-08", "Ölü stok", Category.TIED_UP, Roles.YONETICI,
            "İndirim, tedarikçiye iade veya alımı durdurma seçeneklerini değerlendirin."),
    KR_10("KR-10", "Süresi kaçan belge", Category.AT_RISK, Roles.MUHASEBE,
            "Süre dolmadan kabul, ret veya iptal kararını verin."),
    KR_11("KR-11", "Tarihi yaklaşan stok", Category.LOSS, Roles.YONETICI,
            "Transfer önerisini onaylatın; kalan miktar için indirim veya tedarikçiye iade seçeneğini değerlendirin.");

    /** Tutarlar ayrı toplanır: her bulgu kayıp değildir (RAD-08). */
    public enum Category { LOSS, AT_RISK, TIED_UP }

    private final String code;
    private final String title;
    private final Category category;
    private final String role;
    private final String suggestion;

    RadarRule(String code, String title, Category category, String role, String suggestion) {
        this.code = code;
        this.title = title;
        this.category = category;
        this.role = role;
        this.suggestion = suggestion;
    }

    public static RadarRule ofCode(String code) {
        for (RadarRule r : values()) {
            if (r.code.equals(code)) {
                return r;
            }
        }
        throw new IllegalArgumentException("Bilinmeyen radar kuralı: " + code);
    }

    public String code() { return code; }
    public String title() { return title; }
    public Category category() { return category; }
    public String role() { return role; }
    public String suggestion() { return suggestion; }

    /** Küçük tutarı gizlenen fiyat bulguları. */
    public boolean isPriceRule() {
        return this == KR_02 || this == KR_03;
    }
}
