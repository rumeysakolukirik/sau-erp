# Demo verisi (veri geçişi ile yüklenir)

Bu dosyalar hem **örnek veri** hem de **veri geçişi özelliğinin (GEC-01..06) gösterimi** içindir.
Web'de **Veri Geçişi** ekranından (yönetici ile) sırayla yükleyin:

| Sıra | Dosya | Tür | Ön koşul |
|---|---|---|---|
| 1 | `01-cari-kartlar.csv` | Cari kartlar | — |
| 2 | `02-urun-kartlari.csv` | Ürün kartları | — |
| 3 | `03-cari-acilis-bakiyeleri.csv` | Cari açılış bakiyeleri | 1 |
| 4 | `04-stok-acilis.csv` | Stok açılış miktarları | 2 + **Depolar** ekranında `MERKEZ` kodlu depo |
| 5 | `05-kasa-banka-acilis.csv` | Kasa/banka açılış bakiyeleri | **Kasa ve Banka** ekranında `KASA-01` (kasa) ve `BANKA-01` (banka) |
| — | `99-hatali-ornek-cari.csv` | Cari kartlar | Hata raporunu göstermek için: doğrulayın, aktarmayın |

Her dosya için: **Doğrula (deneme)** → hata yoksa **Aktar** → kontrol toplamlarının "✓ mutabık" olduğunu görün.
Yanlışlıkla aktarılan paket "Aktarım geçmişi"nden **Geri al** ile kaldırılabilir (kayıtlar kullanılmadıysa).

Kontrol toplamları: cari açılış net **128.050,50 TL** (EUR satır 2.500 × 36,5 = 91.250 TL dahil), stok **2.181,5** birim,
kasa/banka **199.170,35**.

VKN/TCKN'ler kontrol hanesi tutan uydurma numaralardır; firma adları ve e-posta adresleri hayalidir (`.example`).

## Market zinciri örneği

Baştan sona market senaryosunun verisi ayrı bir betikle yüklenir: 1 merkez deposu, 2 bölge, 5 şube, iki bayi market,
partili ürünler, bir haftalık gün sonu satışı, faturalar ve transferler. Uygulama açıkken:

```bash
cd e2e && node market.mjs
```

- Yukarıdaki CSV'lerden bağımsızdır; ikisi aynı veritabanında birlikte durabilir. İkinci çalıştırmada yeniden yüklemez.
- Tarihler çalıştırıldığı güne göredir. Serdivan'da 120 koli yoğurt, günde 5 koli satış ve son güne 9 gün: 75 koli elde
  kalır, sistem 70 kolinin Adapazarı'na gönderilmesini önerir.
- Kullanıcılar: `bolge` öneriyi onaylar, `depo` sevk eder, `sube` teslim alır.
- `yonetici`, `muhasebe` ve `bolge` için iki adımlı doğrulama açıksa betik giriş yapamaz; ekran turunun
  (`.github/workflows/ekranlar.yml`) yaptığı gibi deneme ortamında kapatılmalıdır.
