# Liste filtresi kayda girip dönünce kaybolmuyor

**Bir** muhasebe çalışanı **olarak**, fatura, cari veya ürün listesinde yaptığım aramanın kayda girip döndüğümde yerinde
durmasını **istiyorum**, **böylece** "geçen ayın taslakları" gibi bir listeyi her kayıttan sonra baştan süzmeden işleyebilirim.

## Kabul kriterleri
1. Satış faturaları, cari hesaplar ve ürünler listesinde uygulanan filtre ve sayfa adres çubuğunda görünür.
2. Kayda girip tarayıcının geri tuşuyla veya sayfadaki liste düğmesiyle dönünce aynı filtre ve sayfa açılır.
3. Sayfa yenilenince veya bağlantı bir iş arkadaşına gönderilince aynı liste açılır; karşı taraf yalnızca yetkili olduğu kaydı görür.
4. "Tümü" seçimi yeniden açılınca "Aktif"e dönmez.
5. Menüden açılan liste filtresizdir, filtresiz listenin adresi de sade kalır. Adreste bozuk sayfa numarası varsa ilk sayfa açılır.

## Teknik notlar
- Adresi okuyup yazan saf fonksiyonlar `frontend/src/utils/listUrl.js` içindedir (Vitest); ekranlar `useListFilters` hook'unu kullanır.
  Başka bir listeye eklemek için varsayılan filtreleri vermek yeter.
- Formda yazılan ama "Ara"ya basılmayan değer adrese geçmez.
- Aranan metin tarayıcı geçmişinde kalır. Ortak kullanılan bilgisayarda TCKN ile arama yapılırken bu bilinmelidir.
- Geri tuşu, liste düğmesi, yenileme ve menü `e2e/gezinme.spec.mjs` içinde gerçek tarayıcıda denenir.
- Backend ve veritabanı değişmedi.

## Sunumda nasıl anlatılır
"Filtreyi bileşenin belleğinde tutunca sayfadan çıkar çıkmaz siliniyordu. Adres çubuğuna taşıdık; geri tuşu, yenileme ve bağlantı
paylaşma ek kod yazmadan çalışır oldu. Yetki yine sunucuda denetleniyor, bağlantıyı almak veriyi görmek için yetmiyor."
