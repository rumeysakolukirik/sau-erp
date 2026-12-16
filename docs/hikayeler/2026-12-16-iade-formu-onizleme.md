# İade formunda canlı tutar önizlemesi ve miktar kontrolü

**Bir** satış / muhasebe kullanıcısı **olarak**, iade faturası oluştururken iade edeceğim tutarı ve hatalı
miktarları göndermeden önce görmek **istiyorum**, **böylece** müşteriye yanlış tutarlı iade taslağı açmam ve
sunucudan dönen hata mesajlarıyla uğraşmam.

## Kabul kriterleri
1. İade formunda en az bir kalem için miktar girildiğinde matrah, KDV, (varsa) tevkifat ve **tahmini iade tutarı**
   anında görünür; hesap orijinal satırın fiyat, iskonto, KDV ve tevkifat oranıyla yapılır (1 adet × 100 TL, %10
   iskonto, %20 KDV → 108,00 TL).
2. Faturadaki miktardan fazla ya da negatif miktar girilen satırın altında açıklayıcı hata görünür ve
   "İade taslağı oluştur" düğmesi pasif olur.
3. Hiç miktar girilmeden gönderilirse sunucuya istek gitmez, "En az bir kalem için iade miktarı giriniz" uyarısı çıkar.
4. "Tümünü iade et" düğmesi tüm satırları faturadaki miktarla doldurur.
5. İade tarihi varsayılanı kullanıcının **yerel** tarihidir (gece 00:00–03:00 arasında bir önceki gün gelmez).
6. Girişlerde ekran okuyucu etiketleri (`aria-label`, `aria-invalid`, hata için `aria-describedby`) vardır.

## Teknik notlar
- Saf mantık `frontend/src/utils/returnDraft.js` içinde (`buildReturnLines`, `returnPreview`,
  `fullReturnQuantities`, `localIsoDate`); hesap mevcut `invoiceMath.calculateTotals` ile yapılır, yani backend
  `InvoiceCalculator` kurallarıyla (satır bazında 2 hane, yarım yukarı) aynıdır.
- Önceki iadelerle birlikte kalan miktar kontrolü backend'de kalır (bkz. 2026-12-16 hata avı: aynı satır tekrarı).
  Ekran yalnızca faturadaki miktarı üst sınır olarak bilir; kalan miktarı göstermek için ileride
  `InvoiceDetailDto.Line`'a `returnedQuantity` eklenebilir.
- Testler: `frontend/src/utils/returnDraft.test.js` (Vitest). Backend değişikliği yok.

## Sunumda nasıl anlatılır
"İade ekranında kullanıcı miktarı yazarken iade tutarını canlı görüyor; hesap backend'deki fatura hesabıyla aynı
fonksiyonu kullandığı için ekrandaki ile onaylanan tutar tutuyor. Fazla miktar girilirse form daha göndermeden
uyarıyor, son kontrol yine sunucuda yapılıyor; yani hem kullanıcı dostu hem güvenli."
