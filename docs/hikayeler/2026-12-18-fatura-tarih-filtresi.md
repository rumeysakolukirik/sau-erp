# Satış faturası listesinde tarih aralığı ve cari adıyla arama

**Bir** muhasebe / satış kullanıcısı **olarak**, satış faturalarını fatura tarihi aralığına göre süzmek ve cari
adı ya da koduyla aramak **istiyorum**, **böylece** ay sonu kontrolünde veya müşteri telefonla sorduğunda fatura
numarasını bilmeden ilgili faturaları hızlıca bulabileyim.

## Kabul kriterleri
1. `GET /api/v1/invoices?from=YYYY-MM-DD&to=YYYY-MM-DD` yalnızca fatura tarihi bu aralıkta olanları döner; iki uç
   dahildir, uçlardan yalnızca biri de verilebilir.
2. `q` araması fatura no'nun yanında cari kodu, unvanı ve ad-soyadında da çalışır; Türkçe harf duyarsızdır
   ("kırtasiye" → "KIRTASİYE DÜNYASI A.Ş." bulunur).
3. Başlangıç bitişten sonraysa API 400 döner (`from` alanı); ekranda form gönderilmeden kırmızı uyarı çıkar ve
   "Ara" düğmesi pasif olur.
4. Ekranda "Bu ay / Geçen ay / Bu yıl" hazır aralıkları kullanıcının **yerel** tarihine göre doldurulur ve listeyi
   hemen süzer; "Temizle" tüm filtreleri kaldırır.
5. Filtre alanlarında ekran okuyucu etiketleri (`aria-label`, hata için `aria-invalid` / `aria-describedby`) vardır.

## Teknik notlar
- Backend: `InvoiceRepository.search` sorgusuna `issueDate between :from and :to` ve cari için `exists` alt sorgusu
  eklendi. Arama deseni ortak `SearchPatterns.contains` ile üretiliyor (i/ı/İ/I joker; cari listesindeki Türkçe
  harf düzeltmesinin aynısı). Tarih verilmezse 1900-01-01 / 9999-12-31 uçları kullanılıyor: PostgreSQL'de `null`
  tarih parametresi "tür belirlenemedi" hatası verdiği için.
- Mevcut `ix_invoice_party_date (party_id, issue_date)` indeksi cari + tarih filtresinde kullanılabilir; yeni
  migration gerekmedi.
- Frontend: saf mantık `frontend/src/utils/invoiceFilters.js` (`invoiceListParams`, `dateRangeError`,
  `presetRange`), ekran `InvoiceListPage.jsx`. Mobil liste (`status` ile) etkilenmedi; yeni parametreler isteğe bağlı.
- Testler: `InvoiceSearchIntegrationTest` (Testcontainers; yalnızca bu testin kullandığı 2052 yılı),
  `frontend/src/utils/invoiceFilters.test.js` (Vitest: ay sonu, artık yıl, yıl geçişi, gece yarısı).

## Sunumda nasıl anlatılır
"Fatura listesinde artık tarih aralığı ve cari adıyla arama var: muhasebeci 'geçen ayın faturaları' ya da
'Kırtasiye Dünyası'nın faturaları' diye tek tıkla süzebiliyor. Türkçe İ/ı harfleri veritabanında farklı küçültüldüğü
için aramayı ortak bir desen fonksiyonuyla yaptık; ters tarih aralığını hem ekran hem sunucu reddediyor."
