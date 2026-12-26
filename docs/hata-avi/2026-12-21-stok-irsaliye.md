# Hata avı — 2026-12-21 — Stok ve irsaliye (`stock/`)

Alan sırası: fatura (12-16) → fatura kabul (12-18) → cari (12-20) → **stok ve irsaliye**. Sıradaki alan: finans (`finance/`).

## İncelenen dosyalar
- `stock/service/StockService.java` (anlık stok, elle hareket, transfer, negatif stok kontrolü, fatura ters kaydı)
- `stock/service/DespatchService.java` (taslak, onay, iptal, faturaya aktarım, faturalanan miktar)
- `stock/service/ProductService.java`, `stock/service/WarehouseService.java`
- `stock/domain/Despatch.java`, `DespatchLine.java`, `Product.movesStock`
- `stock/repository/StockMovementRepository.java`, `DespatchRepository.java`
- `stock/web/*Controller.java` (rol kontrolleri), `stock/dto/*Request.java` (doğrulamalar)
- İlgili: `invoice/service/InvoiceLifecycleService.approve` (irsaliyeli satırlar stok hareketi üretmez)

## Bulunan hatalar

### 1. Kısmen faturalanmış satış irsaliyesi iptal edilebiliyordu
- **Senaryo:** 10 adetlik satış irsaliyesi onaylanır (stok 50 → 40). İrsaliyeden fatura hazırlanır, 4 adet
  faturalanır ve onaylanır. İrsaliye "APPROVED" kalır (6 adet faturalanmamış). Depo irsaliyeyi iptal eder.
- **Yanlış sonuç:** İptal 10 adedin tamamını ters kayıtla stoğa geri koyuyordu (stok 50). Faturalanan 4 adet
  hem satılmış hem stokta görünüyordu; aynı mal ikinci kez satılabiliyordu. Yalnızca tamamen faturalanmış
  (INVOICED) irsaliye korunuyordu.
- **Düzeltme:** `DespatchService.cancel` onaylı irsaliyede faturalanan miktarı olan bir satır varsa 422 ile
  reddediyor ("önce ilgili fatura iptal edilmeli").
- **Test:** `DespatchInvoiceGuardIntegrationTest.kismen_faturalanmis_irsaliye_iptal_edilemez` (iptal 422, stok 40;
  fatura iptalinden sonra irsaliye iptali kabul, stok 50).

### 2. İptal edilmiş irsaliyeden hazırlanan taslak fatura onaylanabiliyordu
- **Senaryo:** Onaylı irsaliyeden fatura taslağı hazırlanır. Fatura onaylanmadan depo irsaliyeyi iptal eder
  (bu an faturalanan miktar 0 olduğu için iptal serbest). Sonra muhasebe taslak faturayı onaylar.
- **Yanlış sonuç:** Fatura onaylanıyordu. Faturanın irsaliyeli satırları stok düşmediği, irsaliye de iptalle
  stoğu geri aldığı için 10 adet satılmış ama stokta görünüyordu; iptal edilmiş irsaliyenin satırlarına
  "faturalanan miktar" yazılıyordu.
- **Düzeltme:** `DespatchService.applyInvoiced` faturalanan miktarı artırırken irsaliyenin APPROVED/INVOICED
  olmasını şart koşuyor; değilse 422 ve fatura onayı tümüyle geri alınıyor (numara, cari hareket dahil).
- **Test:** `iptal_edilmis_irsaliyeden_hazirlanan_taslak_fatura_onaylanamaz` (onay 422, fatura DRAFT kalır, stok 50).

### 2a. Aynı hatanın eşzamanlı hâli (sağlamlaştırma)
- İrsaliye iptali ile fatura onayı aynı anda gelirse ikisi de diğerinin değişikliğini görmeden kontrolden
  geçebilirdi; çünkü fatura onayı yalnızca satırı değiştiriyor, başlığın `version` alanı artmıyordu.
- **Düzeltme:** `applyInvoiced` dokunduğu irsaliyelerin başlığını `touch` ile güncelliyor; artık her iki işlem de
  `despatch` satırını sürüm kontrolüyle güncelliyor ve ikinci gelen iyimser kilit hatası (409) alıyor.
  Aynı irsaliyeyi aynı anda faturalayan iki faturanın birbirinin miktarını ezmesi de bu sayede engellenir.
- **Test:** Eşzamanlılık CI'da güvenilir biçimde tekrarlanamadığı için ayrı test yazılmadı; sıralı senaryolar
  yukarıdaki iki testte.

## Şüpheler (düzeltilmedi)
- **İptal tarihi sunucu saat dilimiyle:** `DespatchService.cancel` ters kaydı `LocalDate.now()` ile yazıyor;
  fatura tarafı `Europe/Istanbul` kullanıyor. Konteyner UTC çalışırsa gece 00:00–03:00 arası iptaller bir önceki
  güne düşer. Sunucu saat dilimi ayarı doğrulanmalı.
- **Negatif stok kontrolü tarihi dikkate almıyor:** `ensureAvailable` depodaki tüm hareketlerin toplamına bakıyor;
  ileri tarihli bir giriş, bugünkü bir çıkışı mümkün kılabilir. İş kuralı (BR-14) tarih şartı koymuyor; karar
  öğrenciye/hocaya bırakıldı.
- **Stoklu depo/ürün pasife alınabiliyor:** Depoda mal varken depo veya ürün pasife alınabiliyor; sonra o maldan
  transfer veya çıkış yapılamıyor. Bilinçli bir tercih olabilir; uyarı gösterilmesi önerilir.

## Temiz bulunan noktalar
- Negatif stok kontrolü ürün satırlarını kimlik sırasıyla kilitliyor (`findByIdForUpdate`); eşzamanlı çıkışlar sıraya giriyor.
- İrsaliye onayı/iptali `@Version` ile korunuyor; çift onay ikinci istekte 409'a düşüyor.
- Alış irsaliyesi iptali, malın hâlâ depoda olmasını şart koşuyor; transfer aynı depoya yapılamıyor.
- SATIS yalnızca satış irsaliyesi hazırlayabiliyor; onay/iptal yalnızca DEPO; elle hareket ve transfer yalnızca DEPO.
- Sayfa boyutları 1–100 arasında sınırlı; miktar alanlarında `@DecimalMin("0.0001")` ve `@Digits` doğrulaması var.
- Ters kayıtlar `reversalOfId` ile işaretleniyor; ikinci iptal "zaten iptal edilmiş" ile reddediliyor.
