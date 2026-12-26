# Hata avı — 2026-12-24 — Raporlar ve veri geçişi (`report/`, `migration/`)

## İncelenen dosyalar
- `report/service/ReportService.java`, `report/web/ReportController.java`, `report/dto/*`
- `migration/*` (denetleyici, servis, veri türleri), `common/csv/*` (okuyucu, değer çözücü, yazıcı)
- CSV okuyucuyu paylaşan `transfer/service/BranchSalesService.java` (yalnızca dosya okuma bölümü)
- `frontend/src/pages/reports/ReportsPage.jsx`, `frontend/src/pages/migration/MigrationPage.jsx`
- Testler: `ReportIntegrationTest`, `MigrationIntegrationTest`, `CsvValuesTest`, `CsvTest`

## Bulunan hatalar

### 1. `1.500` yazan tutar 1,5 olarak aktarılıyordu
- **Senaryo:** Açılış bakiyesi dosyasında borç `1.500` (bin beş yüz, kuruşsuz).
- **Yanlış sonuç:** Virgül olmadığı için nokta ondalık sayılıyor, cariye 1,50 TL yazılıyordu. Mutabakat da yakalamıyordu,
  çünkü dosya toplamı aynı yanlış okumayla hesaplanıyordu. `1,234.56` da 1,23456 oluyordu.
- **Düzeltme:** `CsvValues.decimal` iki anlama gelebilen yazımı tahmin etmiyor, satır hatası veriyor.
  `1.500,00`, `1500`, `95.5` ve `0.125` eskisi gibi okunuyor. Şube gün sonu dosyası da aynı çözücüyü kullanıyor.
- **Test:** `binlik_mi_ondalik_mi_belli_olmayan_sayi_tahmin_edilmez`.

### 2. Türkçe Excel'in CSV kaydında harfler bozuluyordu
- **Senaryo:** Dosya Excel'de "CSV (noktalı virgülle ayrılmış)" olarak kaydedilir (Windows-1254).
- **Yanlış sonuç:** `Işık Ltd. Şti.` unvanı bozuk karakterlerle, hata verilmeden aktarılıyordu.
- **Düzeltme:** `CsvReader` geçerli UTF-8 olmayan dosyayı Windows-1254 olarak okuyor.
- **Test:** `turkce_excel_kaydi_windows_1254_harfleri_bozulmadan_okunur`.

### 3. Barkod çakışması denemede görünmüyordu
- **Senaryo:** Ürün dosyasında kayıtlı bir barkod ya da aynı barkod iki kez var.
- **Yanlış sonuç:** Deneme "Doğrulandı" diyor, aktarım veritabanının İngilizce tekillik hatasıyla başarısız oluyordu.
- **Düzeltme:** `MigrationService.prepareProducts` barkodu veritabanında ve dosyada arıyor.
- **Test:** `barkod_cakismasi_ve_belirsiz_fiyat_denemede_dogru_satirda_yakalanir`.

### 4. Boş satırdan sonraki hatalar yanlış satır numarasıyla bildiriliyordu
- **Senaryo:** Dosyanın 3. satırı boş, 5. satırı hatalı.
- **Yanlış sonuç:** Rapor "4. satır" diyordu; kullanıcı doğru satırı düzeltmeye çalışıyordu.
- **Düzeltme:** `CsvReader.lines` satırın dosyadaki numarasını da veriyor; veri geçişi ve şube satış dosyası bunu kullanıyor.
- **Test:** `satir_numarasi_atlanan_bos_satirlari_da_sayar` ve 3. maddedeki test.

### 5. Borcunu ödeyen cari panoda "vadesi geçmiş" kalıyordu
- **Senaryo:** A'nın vadesi geçmiş 1.000 TL açılış borcu var ve A bunu öder. B'nin vadesi gelmemiş 5.000 TL borcu var.
- **Yanlış sonuç:** Açılış borcu tahsilatla eşleştirilemediği için gecikmiş sayılmaya devam ediyordu. Üst sınır toplam
  alacak olduğundan B'nin borcu bu hatayı gizliyor, pano 1.000 TL gecikmiş gösteriyordu.
- **Düzeltme:** `ReportService.dashboard` gecikmiş tutarı her carinin kendi bakiyesiyle sınırlıyor.
- **Test:** `OverdueReceivablesIntegrationTest`.

### 6. Deneme sonucunda boş "veritabanı —" toplamı görünüyordu
- **Senaryo:** Veri geçişi ekranında deneme yapılır ya da dosya hatalı çıkar.
- **Yanlış sonuç:** API boş alanı göndermediği için `=== null` denetimi tutmuyor, hiçbir şey yazılmadığı halde ekranda
  "· veritabanı —" yazıyordu.
- **Düzeltme:** Denetim `reconciliation.js` içine alındı; `null` ve `undefined` aynı sayılıyor.
- **Test:** `reconciliation.test.js`.

## Şüpheler (düzeltilmedi)
- **Kısmi açılış ödemesi:** Carinin hem gecikmiş açılışı hem vadesi gelmemiş faturası varsa ödemenin hangisine sayılacağı
  belirsiz; pano gecikmiş tutarı olduğundan fazla gösterebilir. Kesin çözüm açılış borcunun da kapatılabilmesidir.
- **e-Fatura durumu toplamı:** Aynı durumdaki iade faturaları tutara artı yönde ekleniyor. Belge tutarı mı ciro mu
  istendiği iş analizinde yazmıyor.
- **Dövizli kasa/banka açılışı:** Kontrol toplamı farklı para birimlerini topluyor. İki taraf da aynı yolla toplandığı için
  mutabakat doğru çalışıyor, ama sayı tek başına anlamlı değil.
- **Veritabanı hata metni:** Öngörülmeyen bir kayıt hatasında veritabanının kendi mesajı ekrana geliyor. Yalnızca yönetici
  görür; genel bir mesaj daha uygun olabilir.

## Temiz bulunan noktalar
- Taslak, iptal ve ret raporlara girmiyor; iadeler eksi, dövizli belgeler kendi kuruyla TL.
- KDV özetinde satış ve alış tevkifatı ayrı hesaplanıyor.
- Yetkiler: SATIS yalnızca satış raporunu ve panoyu görüyor; aktarım ve geri alma yalnızca YONETICI.
- Aktarım tek işlemde ve kilit altında; aynı dosya iki sekmeden aktarılamıyor. Geri alma stok veya kasayı eksiye düşüremiyor.
- CSV çıktısında formül enjeksiyonu engelleniyor; SQL parametreleri bağlanıyor, `groupBy` SQL'e yazılmıyor.
