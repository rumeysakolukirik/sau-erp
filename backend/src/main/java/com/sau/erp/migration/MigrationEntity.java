package com.sau.erp.migration;

import java.util.List;

/**
 * Aktarılabilir veri türleri, CSV sütunları ve şablon örnek satırı (İş Analiz GEC-01..06).
 * Sütun adları Türkçe ve büyük/küçük harf duyarsızdır; zorunlu sütunlar "*" ile işaretlidir.
 */
public enum MigrationEntity {

    PARTY("Cari kartlar", "Satır sayısı",
            List.of("kod*", "rol*", "tip*", "unvan", "ad", "soyad", "vkn_tckn*", "vergi_dairesi", "para_birimi",
                    "vade_gun", "risk_limiti", "eposta", "telefon"),
            List.of("M-001", "MUSTERI", "TUZEL", "Örnek Ticaret A.Ş.", "", "", "1234567890", "Sakarya", "TRY", "30",
                    "100000", "muhasebe@ornek.com.tr", "02642950000")),
    PRODUCT("Ürün kartları", "Satır sayısı",
            List.of("kod*", "ad*", "tur*", "birim*", "kdv_orani*", "barkod", "alis_fiyati", "satis_fiyati",
                    "para_birimi", "stok_takibi", "min_stok", "tarih_turu"),
            List.of("U-001", "A4 Fotokopi Kağıdı", "MAL", "ADET", "20", "8690000000017", "95,50", "120,00", "TRY", "E", "50", "")),
    PARTY_OPENING("Cari açılış bakiyeleri", "Net bakiye (TL) = Σ borç×kur − Σ alacak×kur",
            List.of("cari_kod*", "tarih*", "vade", "borc", "alacak", "para_birimi", "kur", "aciklama"),
            List.of("M-001", "30.11.2026", "31.01.2027", "15000,00", "", "TRY", "1", "Eski sistem devir bakiyesi")),
    STOCK_OPENING("Stok açılış miktarları", "Toplam miktar",
            List.of("urun_kod*", "depo_kod*", "tarih*", "miktar*", "birim_maliyet", "parti_no", "son_tarih"),
            List.of("U-001", "MERKEZ", "30.11.2026", "250", "95,50", "", "")),
    TREASURY_OPENING("Kasa/banka açılış bakiyeleri", "Toplam tutar (eksi = borçlu banka hesabı)",
            List.of("hesap_kod*", "tarih*", "tutar*", "aciklama"),
            List.of("KASA-01", "30.11.2026", "12500,00", "Devir"));

    private final String label;
    private final String controlTotal;
    private final List<String> columns;
    private final List<String> example;

    MigrationEntity(String label, String controlTotal, List<String> columns, List<String> example) {
        this.label = label;
        this.controlTotal = controlTotal;
        this.columns = columns;
        this.example = example;
    }

    public String label() {
        return label;
    }

    public String controlTotal() {
        return controlTotal;
    }

    /** Sütun adları ("*" olmadan). */
    public List<String> columnNames() {
        return columns.stream().map(c -> c.replace("*", "")).toList();
    }

    public List<String> requiredColumns() {
        return columns.stream().filter(c -> c.endsWith("*")).map(c -> c.replace("*", "")).toList();
    }

    public List<String> example() {
        return example;
    }
}
