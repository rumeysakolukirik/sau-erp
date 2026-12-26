# Hata avı — 2026-12-18 — Fatura kabul (`inbox/`)

Alan sırası: önceki kayıt fatura kesme (2026-12-16) idi; bugün sıradaki alan fatura kabul (gelen kutusu).

## İncelenen dosyalar
- `inbox/service/InboxService.java` (belge alma, elle giriş ve düzeltme, eşleştirme, atama, sorgular)
- `inbox/service/InboxDecisionService.java` (kabul, ret, alış faturasına aktarım, süresi dolanların otomatik kabulü)
- `inbox/service/InboxCheckService.java` (PARTY_MATCH, DUPLICATE, TOTALS, VAT_CALC, PRODUCT_MATCH, DESPATCH_MATCH, DEADLINE)
- `inbox/workflow/StateMachineApprovalWorkflow.java` (onay limiti, BR-13)
- `inbox/web/InboxController.java`, `inbox/dto/*`, `inbox/repository/InboxDocumentRepository.java`, `inbox/domain/*`
- Şema: `V1__*.sql` (inbox tabloları, `ux_inbox_ettn`), `V4__inbox.sql`
- Ekran: `frontend/src/pages/inbox/InboxDetailPage.jsx` (düğmelerin hangi durumda göründüğü)
- Test: `InboxIntegrationTest`

## Bulunan hatalar

### 1. Elle girilen belgede VKN düzeltilince eski cari eşleşmesi kalıyor, ürün eşleşmeleri kayboluyordu
- **Senaryo:** E-posta ile gelen fatura VKN'si A tedarikçisininki yazılarak girilir (cari A ile otomatik eşleşir).
  Hata fark edilir, `PUT /inbox/{id}` ile VKN B tedarikçisininkine düzeltilir.
- **Yanlış sonuç:** `updateManual` yalnızca başlığı ve satırları yeniden yazıyordu; `partyId` A'da kaldı.
  PARTY_MATCH yine "geçti" gösterdi, belge kabul edilip aktarılınca **B'nin faturası A'nın carisine borç olarak**
  işlendi. (`match-party` ucu VKN uyuşmazlığını reddeder ama düzeltme bu kontrolü atlıyordu.) Ayrıca satırlar
  yeniden oluşturulduğu için ürün eşleşmeleri silindi; kullanıcı fark etmezse aktarımda stok girişi yapılmadı.
- **Düzeltme:** `InboxService.updateManual` VKN değiştiyse cariyi yeni numarayla yeniden eşleştiriyor (kayıtlı cari
  yoksa eşleşmeyi kaldırıyor); satırları belge alınırken olduğu gibi satıcı ürün koduyla yeniden eşleştiriyor
  (ortak `matchProducts` yardımcısı).
- **Test:** `elle_girilen_belge_duzeltilince_cari_ve_urun_yeniden_eslesir` (A → B: cari B, ürün eşli, kontroller PASS;
  B → carisi olmayan VKN: eşleşme yok, PARTY_MATCH FAIL, kabul 422).

### 2. Karar verilmiş belgenin kontrolleri yeniden yazılabiliyordu
- **Senaryo:** Ticari fatura reddedilir (ya da kabul edilip alış faturasına aktarılır). Daha sonra
  `POST /inbox/{id}/recheck` çağrılır (ekranda düğme gizli, ama API açık).
- **Yanlış sonuç:** Kararın dayandığı kontrol sonuçları silinip bugünün verisiyle yeniden yazılıyordu; örneğin
  reddedilmiş ticari faturada süre geçince "Yanıt süresi doldu; fatura kabul edilmiş sayılır" FAIL'i, cari pasife
  alınınca kayıtlı belgede PARTY_MATCH FAIL görünüyordu.
- **Düzeltme:** `InboxService.recheck(Long)` artık `requireOpen` ile yalnızca açık (NEW / IN_REVIEW /
  PENDING_APPROVAL) belgede çalışıyor; kapalı belgede 422 "…değiştirilemez".
- **Test:** `karar_verilmis_belgede_kontroller_yeniden_calistirilamaz`.

## Şüpheler (düzeltilmedi)
- **Kâğıt / e-posta belgede TICARIFATURA senaryosu:** `ManualInboxRequest.profile` TICARIFATURA kabul ediyor.
  Bu durumda 8 günlük yanıt süresi ve otomatik kabul işliyor, kabulde ETTN boş olsa bile entegratöre uygulama
  yanıtı gönderiliyor (mock başarılı dönüyor; gerçek entegratör reddeder). Ticari senaryo yalnızca e-Fatura
  kanalında anlamlı; elle girişte TICARIFATURA'nın yasaklanması ya da ETTN zorunlu tutulması iş analiziyle teyit edilmeli.
- **Düzeltmede ETTN mükerrerliği:** `createManual` ETTN tekrarını 409 ile açıkça reddediyor, `updateManual` etmiyor;
  veritabanındaki `ux_inbox_ettn` tekil indeksi yine yakalıyor (genel bütünlük hatası olarak döner), yani veri bozulmuyor,
  yalnızca mesaj daha genel.
- **Ürün eşleşmesi kaldırılamıyor:** `IdRequest.id` `@NotNull` olduğu için yanlış eşleştirilen satır "eşleşmesiz"
  yapılamıyor, yalnızca başka ürüne bağlanabiliyor. Servis `null`'ı destekliyor; hata değil, küçük iyileştirme konusu.
- **Elle eşleştirilen ürünler düzeltmede korunmuyor:** düzeltmeden sonra yalnızca koda göre eşleşenler geri geliyor;
  kodsuz satırlar elle yeniden eşleştirilmeli (PRODUCT_MATCH WARN bunu gösteriyor).

## Temiz bulunan noktalar
- Onay limiti (BR-13): MUHASEBE limit üstünü yalnızca onaya gönderebiliyor; onay bekleyeni yalnızca YONETICI kabul / ret ediyor.
- Ret gerekçesi zorunlu; ticari faturada süresi dolmuşsa ret engelleniyor, kabulde yanıt gönderilmiyor (BR-11).
- Mükerrer kontrolü (BR-12) hem gelen kutusunda hem kayıtlı alış faturalarında yapılıyor; reddedilen belge hariç.
- Aynı belgenin iki kez aktarımı: durum kontrolü + `ux_invoice_purchase_no (party_id, invoice_no)` tekil indeksi
  eşzamanlı ikinci aktarımı da engelliyor.
- XML alımı XXE'ye kapalı (testli); ETTN tekrarında 409.
- Tevkifat: `ödenecek < matrah + KDV` farkı aktarımda tevkifat olarak yazılıyor; ödenecek büyükse TOTALS FAIL.
- Yetkiler: DEPO yalnızca okuyor; elle giriş/eşleştirme/aktarım MUHASEBE; otomatik kabul görevi YONETICI.
