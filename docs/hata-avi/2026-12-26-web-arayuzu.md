# Hata avı — 2026-12-26 — Web arayüzü (`frontend/src`)

Sıradaki alan web arayüzüydü; fatura, fatura kabul, cari, stok, finans, raporlar ve güvenlik daha önce incelendi
(kayıtların bir kısmı henüz birleştirilmemiş PR'larda).

## İncelenen dosyalar
- `api/`, `auth/`, `context/`, `hooks/`, `components/`, `utils/` klasörlerinin tamamı
- `pages/` altındaki bütün ekranlar (`migration/` hariç: açık PR #38 değiştiriyor)
- Karşılaştırma için backend: `InvoiceCalculator`, `InvoiceService`, `UblInvoiceBuilder`, `InboxService.daysLeft`,
  `ManualInboxRequest`, `ReconciliationService`, `LotService`

## Bulunan hatalar

### 1. Fatura önizlemesi sunucudan 1 kuruş eksik çıkabiliyordu
- **Senaryo:** Matrahı 21,35 TL olan kaleme %10 KDV. Doğru KDV 2,135 → 2,14.
- **Yanlış sonuç:** Ekranda 2,13, kaydedince 2,14. Bilgisayar 2,135'i 2,13499… olarak tutuyor, eklenen `EPSILON` bunu
  düzeltmeye yetmiyordu.
- **Düzeltme:** `utils/invoiceMath.js` sonucu önce 15 anlamlı haneye indiriyor, sonra yuvarlıyor. 12 milyon örnekte tam sayı
  hesabıyla karşılaştırıldı: eski yöntem 28.713 örnekte yanlıştı, yenisi hiçbirinde.
- **Test:** `invoiceMath.test.js` — `tam yarım kuruş…`

### 2. Gece 00.00–03.00 arasında "bugün" dün oluyordu
- **Senaryo:** Saat 01.00'de yeni fatura, tahsilat, irsaliye, stok hareketi veya gelen fatura ekranı açılır.
- **Yanlış sonuç:** Tarih kutusuna dünün tarihi gelir. Ayın 1'inde kasa ekstresi geçen ayı, 1 Ocak'ta cari ekstre
  başlangıcı bitişinden sonra olan bir aralığı ister. Neden: `toISOString()` UTC'ye çevirir.
- **Düzeltme:** Yedi ekranda hazır olan `localIsoDate()` kullanıldı. **Kalan:** Yaşlandırma ve Stok İşlemleri ekranları; açık PR #37
  aynı satırların yanını değiştirdiği için o birleşince düzeltilecek.
- **Test:** `utils/today.test.js` kaynak kodu tarar; `toISOString()` yeniden kullanılırsa kırılır (kalan iki ekran listede yazılı).

### 3. Mutabakat itirazında karşı tarafın bakiyesi yanlış kaydediliyordu
- **Senaryo:** İtirazda bakiye olarak `1.500` yazılır, ya da kutu boş bırakılıp Tamam'a basılır.
- **Yanlış sonuç:** 1,50 TL veya 0,00 TL kaydedilir. Yanıt bir kez girilebildiği için ekrandan düzeltilemez.
  `1.234,56` yazınca da "bakiye girilmelidir" hatası çıkıyordu.
- **Düzeltme:** `utils/money.js` → `parseMoney`. Okunamayan yazım kaydedilmez, kullanıcıya örnek yazım gösterilir.
- **Test:** `money.test.js`

### 4. Elle girilen gelen faturada boş birim fiyat 0 TL kaydediliyordu
- **Senaryo:** Kâğıt fatura girilirken birim fiyat unutulur.
- **Yanlış sonuç:** `Number('')` 0 olduğu için sunucudaki "zorunlu" kontrolü atlanıyor, fatura 0 TL ile kutuya giriyordu.
  Miktar boşsa sunucu reddediyor ama hangi kutunun hatalı olduğu görünmüyordu.
- **Düzeltme:** Boş sayı `null` gider; miktar ve fiyat hataları kutunun altında yazar.
- **Test:** `inboxForm.test.js` — `boş bırakılan birim fiyat ve miktar…`

### 5. Fatura tipi değişince gizlenen vergi alanları hesaba ve belgeye giriyordu
- **Senaryo a:** Tevkifatlı faturada oran %50 girilir, sonra tip "Satış" yapılır. Önizleme tevkifatı düşmeye devam eder
  (1.200 yerine 1.100 TL).
- **Senaryo b:** KDV %0 iken istisna kodu yazılır, sonra KDV %20 yapılır. Kutu kaybolur ama kod sunucuya gider ve
  UBL'de %20 KDV'li satıra istisna kodu yazılır.
- **Düzeltme:** `utils/invoiceLine.js` → `visibleTaxFields`; önizleme ve kayıt aynı satırı kullanır.
- **Test:** `invoiceLine.test.js`

### 6. Çek listesinde farklı para birimleri toplanıyordu
- **Senaryo:** Listede 1.000 TL ve 500 USD çek var. **Yanlış sonuç:** "Listelenen toplam 1.500,00".
- **Düzeltme:** Her para birimi için ayrı toplam. **Test:** `money.test.js` — `totalsByCurrency`

### 7. Karara bağlanan e-Faturada "(undefined gün kaldı)" yazıyordu
- **Neden:** Belge kapanınca API `daysLeft` alanını göndermiyor, ekran yalnızca `null` değerine bakıyordu. Aynı nedenle limiti
  olmayan caride "Tanımsız" yerine "—", minimumu olmayan üründe "— adet" görünüyordu.
- **Düzeltme:** `daysLeftText` ve `== null`. **Test:** `inboxForm.test.js` (limit ve minimum yazılarının testi yok)

### 8. Dün gelen iş "bugünden beri" bekliyor görünüyordu
- **Senaryo:** Belge dün 17.00'de yöneticiye gider, bu sabah 09.00'da bakılır; 24 saat dolmadığı için "bugünden beri" yazar.
- **Düzeltme:** Takvim günü sayılıyor. **Test:** `approvalSteps.test.js`

### 9. Dosya açılamayınca gerçek neden gizleniyordu
- **Senaryo:** Yetkisi olmayan kullanıcı eki açar. **Yanlış sonuç:** "Sunucuya ulaşılamadı…" yazar.
- **Düzeltme:** `api.openBlob` sunucunun mesajını gösteriyor. **Test:** `client.test.js`

### 10. Depo veya ürün değişince eski parti seçimi gizlice gönderiliyordu
- **Senaryo:** İrsaliyede parti seçilir, sonra depo değiştirilir. Kutu "Tarihi en yakın olan (önerilen)" gösterir ama eski
  parti gider, sunucu onayda reddeder. Stok işlemlerinde eksik sayımda da aynısı oluyordu.
- **Düzeltme:** Depo veya ürün değişince parti seçimi temizlenir. **Test:** Yok (ekran davranışı), elle denenmeli.

### 11. Hatalı gün sonu dosyası düzeltilince yeniden yüklenemiyordu
- **Senaryo:** CSV'de hatalı satır çıkar, dosya aynı adla düzeltilip "Satışları işle"ye yeniden basılır. Tarayıcı, seçimden
  sonra değişen dosyayı göndermez; aynı dosyayı yeniden seçmek de bir şey yapmaz.
- **Düzeltme:** Hatadan sonra dosya seçimi boşaltılır. **Test:** Yok, elle denenmeli.

## Şüpheler (düzeltilmedi)
- **Mobil:** `CollectionScreen.js` de tarihi `toISOString()` ile hesaplıyor; gece alınan tahsilat dünün tarihiyle kaydedilir.
  Mobil alanının sırasında düzeltilmeli.
- **Sayfa yenilenince form sıfırlanıyor:** Cari kartta tahsilat veya mutabakat işlemi bütün sayfayı yeniden yüklüyor; ekstre için
  seçilen tarih aralığı varsayılana dönüyor. `DataState` ortak bileşen ve PR #37 onu değiştiriyor; ondan sonra bakılmalı.
- **Ağ kesintisi mesajı İngilizce:** Bağlantı koparsa tarayıcının "Failed to fetch" yazısı görünüyor (`api/client.js`).
- **Birim fiyat iki haneyle gösteriliyor:** 33,3333 olan fiyat fatura detayında 33,33 görünür; satır tutarı doğrudur.
- **Ödeme formu:** Para birimi değişince eski hesap seçimi istekte kalıyor; sunucu reddediyor, yanlış kayıt oluşmuyor.

## Temiz bulunan noktalar
- Rota sırası, menü rolleri ve şube çalışanı kısıtı (`centralOnly`) tutarlı.
- `useApi` ve `SearchSelect` geç gelen eski yanıtı ekrana yazmıyor.
- VKN/TCKN kontrol hanesi, sanal liste penceresi, klavye akışı ve iade miktarı kontrolleri doğru.
- XML ve e-posta içeriği düz metin olarak basılıyor; `dangerouslySetInnerHTML` yok.
