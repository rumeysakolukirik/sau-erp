# İş Analiz Dokümanı — Web Tabanlı Ticari Yönetim (ERP) Uygulaması

> Sakarya Üniversitesi 2026-2027 · Sürüm 0.1 · 13 Aralık 2026

## İçindekiler

1. [Amaç ve Kapsam](#1-amaç-ve-kapsam)
2. [Terimler Sözlüğü](#2-terimler-sözlüğü)
3. [Paydaşlar ve Roller](#3-paydaşlar-ve-roller)
4. [Mevcut Durum ve Hedef Durum](#4-mevcut-durum-ve-hedef-durum)
5. [Fonksiyonel Gereksinimler](#5-fonksiyonel-gereksinimler)
6. [İş Süreçleri](#6-iş-süreçleri)
7. [Durum Modelleri](#7-durum-modelleri)
8. [İş Kuralları](#8-iş-kuralları)
9. [Raporlar](#9-raporlar)
10. [Fonksiyonel Olmayan Gereksinimler](#10-fonksiyonel-olmayan-gereksinimler)
11. [Varsayımlar, Kısıtlar ve Kapsam Dışı](#11-varsayımlar-kısıtlar-ve-kapsam-dışı)

---

## 1. Amaç ve Kapsam

### 1.1 Amaç

Orta ölçekli bir ticari işletmenin fatura, cari, stok ve finans işlerini tek bir web uygulamasında, şirket içi kullanım için yönetmek. Uygulama; satış faturasını alıcının mükellefiyetine göre e-Fatura veya e-Arşiv olarak keser, tedarikçiden gelen faturaları tek kutuda toplayıp kontrol ve onaydan geçirir, tüm belgelerden stok ve cari hareketlerini tutarlı biçimde üretir ve yönetime/mali müşavire mutabık raporlar sunar.

### 1.2 Kapsam

| Modül | Kısa açıklama |
|---|---|
| **Cari Yönetimi** | Müşteri/tedarikçi kartları, cari hareketler, bakiye, vade, risk, mutabakat |
| **Stok Yönetimi** | Ürün/hizmet kartları, depolar, stok hareketleri, irsaliye |
| **Fatura Kesme** | Satış ve iade faturası, e-Fatura/e-Arşiv, entegratöre gönderim, durum takibi |
| **Fatura Kabul** | Gelen kutusu, eşleştirme, kontrol, onay akışı, kabul/ret, alış faturasına aktarım |
| **Finans** | Kasa, banka, tahsilat, ödeme, çek/senet, fatura kapama |
| **Raporlama ve Aktarım** | Yönetim raporları, mali müşavir aktarım dosyası |
| **Veri Geçişi** | Eski uygulamadan kontrollü, mutabakatlı aktarım |
| **Kullanıcı ve Yetki** | Rol bazlı erişim, 2FA, SSO (Keycloak) |

---

## 2. Terimler Sözlüğü

| Terim | Açıklama |
|---|---|
| **Cari** | Şirketin alacak/borç ilişkisi olan müşteri veya tedarikçi hesabı |
| **Cari hareket** | Cari bakiyeyi değiştiren her kayıt (fatura, tahsilat, ödeme, açılış vb.). Borç (B) / Alacak (A) olarak tutulur |
| **VKN / TCKN** | Vergi Kimlik Numarası (10 hane, tüzel kişi) / T.C. Kimlik Numarası (11 hane, gerçek kişi) |
| **GİB** | Gelir İdaresi Başkanlığı |
| **e-Fatura** | Yalnızca GİB e-Fatura sistemine kayıtlı mükellefler arasında düzenlenen elektronik fatura |
| **e-Arşiv Fatura** | e-Fatura sistemine kayıtlı **olmayan** alıcılara (kişi veya firma) düzenlenen elektronik fatura |
| **Kayıtlı kullanıcı listesi** | GİB'in e-Fatura mükelleflerini ve posta kutusu etiketlerini (alias) yayımladığı liste |
| **Entegratör** | Faturaları GİB'e/alıcıya ileten özel entegrasyon firması. Bu projede sahte (mock) servistir |
| **UBL-TR** | e-Fatura için kullanılan XML standardı |
| **ETTN** | Evrensel Tekil Tanımlama Numarası; her faturanın UUID'si |
| **Senaryo (profil)** | `TEMELFATURA` (kabul/ret yok), `TICARIFATURA` (alıcı 8 gün içinde kabul/ret yanıtı verebilir), `EARSIVFATURA` |
| **Fatura tipi** | `SATIS`, `IADE`, `TEVKIFAT`, `ISTISNA` vb. |
| **Tevkifat** | KDV'nin bir kısmının alıcı tarafından beyan edilmesi |
| **İrsaliye** | Malın sevkini belgeleyen evrak |
| **Kapama** | Bir tahsilat/ödemenin bir veya birden çok faturayla eşleştirilmesi |
| **Mutabakat** | Belirli bir tarihteki cari bakiyenin karşı tarafla teyitleşmesi |
| **Yaşlandırma** | Açık bakiyelerin vadesine göre gün aralıklarına bölünmesi (0-30, 31-60…) |

---

## 3. Paydaşlar ve Roller

### 3.1 Roller

| Rol | Kodu | Sorumluluk |
|---|---|---|
| Muhasebe / Finans | `MUHASEBE` | Fatura kabul ve onay, alış faturası kaydı, tahsilat/ödeme, çek/senet, mutabakat, mali müşavir aktarımı |
| Satış | `SATIS` | Müşteri kartı, satış faturası taslağı, satış irsaliyesi, müşteri bakiye/risk görüntüleme |
| Depo | `DEPO` | Ürün kartı, stok giriş/çıkış, irsaliye, sayım, stok sorgu |
| Yönetici | `YONETICI` | Tüm raporlar, risk limiti ve onay limitleri, kullanıcı/rol yönetimi, sistem parametreleri |

Bir kullanıcının birden fazla rolü olabilir. Kullanıcılar ve roller Keycloak'ta (arka planda OpenLDAP) yönetilir.

### 3.2 Yetki Matrisi

`O` = Oku, `Y` = Yaz (oluştur/düzenle), `N` = Onayla, `—` = Erişim yok

| İşlem | MUHASEBE | SATIS | DEPO | YONETICI |
|---|---|---|---|---|
| Cari kart | O/Y | O/Y (yalnız müşteri) | O | O/Y |
| Risk limiti değiştirme | O | O | — | Y |
| Cari ekstre | O | O (yalnız müşteri) | — | O |
| Ürün kartı | O | O | O/Y | O/Y |
| Stok hareketi / irsaliye | O | O/Y (satış irsaliyesi) | O/Y | O |
| Satış faturası taslağı | O/Y | O/Y | — | O |
| Satış faturası onay ve gönderim | Y/N | — | — | N |
| Fatura iptali | Y | — | — | N |
| Gelen kutusu | O/Y/N | — | O (irsaliye eşleştirme) | O/N |
| Tahsilat / ödeme / çek-senet | O/Y | O (tahsilat) | — | O |
| Kasa / banka hareketi | O/Y | — | — | O |
| Mutabakat | O/Y | — | — | O |
| Raporlar | O | O (satış raporları) | O (stok raporları) | O |
| Mali müşavir aktarımı | Y | — | — | O |
| Veri geçişi | Y | — | — | N |
| Kullanıcı / rol / parametre | — | — | — | Y |

---

## 4. Mevcut Durum ve Hedef Durum

| Konu | Mevcut durum (varsayım) | Hedef durum |
|---|---|---|
| Fatura kesme | Masaüstü uygulamada fatura girilip entegratör portalına ayrıca yükleniyor | Fatura bir kez girilir; e-Fatura/e-Arşiv seçimi otomatik, gönderim ve durum takibi uygulama içinde |
| Gelen faturalar | e-Fatura portalda, e-posta ile gelenler posta kutusunda, kâğıtlar klasörde | Hepsi tek gelen kutusunda; kontroller otomatik, onay akışı izlenebilir |
| Cari bakiye | Excel ile takip, dönem sonunda farklar çıkıyor | Her belge otomatik cari hareket üretir; bakiye her an güncel ve mutabakat kayıtlı |
| Stok | Fatura ile stok bağımsız, sayım farkları yüksek | İrsaliye/fatura stok hareketi üretir; anlık stok depo bazında izlenir |
| Raporlama | Mali müşavire ay sonunda dağınık dosyalar gidiyor | Standart aktarım dosyası ve mutabık raporlar |

---

## 5. Fonksiyonel Gereksinimler

Öncelik: **M** = Must, **S** = Should, **C** = Could (bkz. Yol Haritası §3).

### 5.1 Ortak Tanımlar (TAN)

| ID | Gereksinim | Öncelik |
|---|---|---|
| TAN-01 | Şirket bilgileri (unvan, VKN, vergi dairesi, adres, e-Fatura etiketi) tanımlanabilmeli | M |
| TAN-02 | Birimler (Adet, Kg, Lt, Saat…) UBL birim kodlarıyla tanımlanabilmeli | M |
| TAN-03 | KDV oranları (%0, %1, %10, %20) parametrik tutulmalı | M |
| TAN-04 | Döviz cinsleri ve tarih bazlı kurlar girilebilmeli | S |
| TAN-05 | Fatura numara serileri (3 karakter önek + yıl + 9 hane sıra) belge türü bazında tanımlanabilmeli | M |

### 5.2 Cari Yönetimi (CAR)

| ID | Gereksinim | Öncelik |
|---|---|---|
| CAR-01 | Cari kart oluşturma/düzenleme: kod, tür (müşteri/tedarikçi/her ikisi), kişi türü (tüzel/gerçek), unvan veya ad-soyad, VKN/TCKN, vergi dairesi, para birimi, vade günü | M |
| CAR-02 | Bir cariye birden fazla adres (fatura/sevk) ve iletişim kişisi eklenebilmeli | M |
| CAR-03 | VKN (10 hane) ve TCKN (11 hane) algoritmik olarak doğrulanmalı; aynı VKN/TCKN ile ikinci kart açılamamalı | M |
| CAR-04 | Cari kartta e-Fatura mükellefiyeti ve posta kutusu etiketi tutulmalı; "Mükellefiyet sorgula" ile (mock) kayıtlı kullanıcı listesinden güncellenebilmeli | M |
| CAR-05 | Cari hareketler (borç/alacak) faturalardan, tahsilat/ödemelerden ve açılış kayıtlarından otomatik oluşmalı; elle hareket yalnızca "açılış/düzeltme" tipinde ve MUHASEBE rolüyle girilebilmeli | M |
| CAR-06 | Cari kartta anlık bakiye, vadesi geçmiş bakiye ve kullanılabilir risk gösterilmeli | M |
| CAR-07 | Risk limiti tanımlanabilmeli; limit aşılacaksa satış faturası onayında uyarı/engel verilmeli (parametre) | M |
| CAR-08 | Tarih aralığına göre cari ekstre alınabilmeli (PDF/Excel) | M |
| CAR-09 | Mutabakat kaydı: dönem sonu bakiyesi, gönderim tarihi, karşı taraf yanıtı (onay/itiraz) ve açıklama | S |
| CAR-10 | Pasife alınan cari için yeni belge kesilememeli, geçmiş kayıtlar görüntülenebilmeli | M |

### 5.3 Stok Yönetimi (STK)

| ID | Gereksinim | Öncelik |
|---|---|---|
| STK-01 | Ürün/hizmet kartı: kod, ad, tür (mal/hizmet), birim, KDV oranı, barkod, alış/satış fiyatı, stok takibi yapılsın mı, minimum stok | M |
| STK-02 | Birden fazla depo tanımlanabilmeli | M |
| STK-03 | Stok hareketleri: giriş, çıkış, depolar arası transfer, sayım farkı, açılış | M |
| STK-04 | Hizmet türü ürünler ve "stok takibi yok" işaretli ürünler stok hareketi üretmemeli | M |
| STK-05 | Satış/alış irsaliyesi düzenlenebilmeli; irsaliye stok hareketi üretmeli | S |
| STK-06 | İrsaliyesi olan satırlar faturaya aktarıldığında ikinci kez stok hareketi oluşmamalı | S |
| STK-07 | Depo ve ürün bazında anlık stok, minimum stok altındaki ürünler listelenebilmeli | M |
| STK-08 | Negatif stoğa düşecek çıkış, parametreye göre engellenmeli veya uyarı vermeli | M |
| STK-09 | Stok hareket geçmişi (hangi belgeden geldiği ile) izlenebilmeli | M |

### 5.4 Fatura Kesme (FKS)

| ID | Gereksinim | Öncelik |
|---|---|---|
| FKS-01 | Satış faturası taslağı: cari, tarih, vade, para birimi/kur, satırlar (ürün, miktar, birim fiyat, iskonto, KDV) | M |
| FKS-02 | Satır ve belge toplamları (mal hizmet toplamı, iskonto, KDV matrahı, oran bazında KDV, tevkifat, ödenecek tutar) otomatik hesaplanmalı | M |
| FKS-03 | Onay anında alıcı e-Fatura mükellefi ise **e-Fatura**, değilse **e-Arşiv** otomatik seçilmeli; e-Fatura için senaryo (TEMEL/TİCARİ) seçilebilmeli | M |
| FKS-04 | Onaylanan faturaya seriye göre numara ve ETTN atanmalı, UBL-TR XML üretilmeli | M |
| FKS-05 | Fatura (mock) entegratöre gönderilmeli; gönderim denemeleri, yanıt kodları ve XML saklanmalı | M |
| FKS-06 | Fatura durumu (gönderildi, teslim edildi, kabul, ret, hata) izlenebilmeli; durum değişiklikleri tarihçesiyle tutulmalı | M |
| FKS-07 | Hata alan gönderim yeniden denenebilmeli | M |
| FKS-08 | Fatura onayı stok çıkışı (irsaliyesiz satırlar için) ve cari borç hareketi üretmeli | M |
| FKS-09 | İade faturası, ilgili satış faturasına referansla kesilebilmeli; stok girişi ve cari alacak üretmeli | S |
| FKS-10 | Ticari faturaya alıcıdan ret gelirse fatura "Reddedildi" olmalı ve cari/stok hareketleri ters kayıtla geri alınmalı | S |
| FKS-11 | İrsaliyeden fatura oluşturulabilmeli (birden çok irsaliye → tek fatura) | S |
| FKS-12 | Fatura PDF görüntüsü oluşturulabilmeli | C |

### 5.5 Fatura Kabul (FKB)

| ID | Gereksinim | Öncelik |
|---|---|---|
| FKB-01 | Tek gelen kutusu: (a) entegratörden gelen e-Faturalar, (b) e-posta ile gelen PDF/XML faturalar, (c) taranan kâğıt faturalar | M |
| FKB-02 | e-Fatura XML'i otomatik ayrıştırılmalı (gönderen VKN, numara, ETTN, tarih, satırlar, toplamlar); PDF/kâğıt için alanlar elle girilmeli ve dosya eklenmeli | M |
| FKB-03 | Gönderen VKN ile cari kart otomatik eşleşmeli; eşleşmezse yeni tedarikçi kartı önerilmeli | M |
| FKB-04 | Otomatik kontroller: mükerrer fatura (aynı tedarikçi + numara veya ETTN), tutar/KDV hesap tutarlılığı, irsaliye/sipariş eşleşmesi, satır ürün eşleşmesi | M |
| FKB-05 | Belge onay akışına girmeli; tutar onay limitini aşarsa YONETICI onayı gerekmeli (jBPM) | S |
| FKB-06 | Ticari senaryolu e-Faturalar için kabul/ret yanıtı 8 günlük süre içinde verilmeli; süresi yaklaşanlar uyarılmalı | M |
| FKB-07 | Ret durumunda ret gerekçesi zorunlu; ticari e-Faturada ret yanıtı entegratöre gönderilmeli | M |
| FKB-08 | Kabul edilen belge tek tıkla **alış faturasına** aktarılmalı; aktarım stok girişi ve cari alacak hareketi üretmeli | M |
| FKB-09 | Gelen kutusundaki belgeler sorumlu kişiye atanabilmeli ve durumuna göre filtrelenebilmeli | S |
| FKB-10 | E-posta kutusundan faturaların otomatik çekilmesi | C |

### 5.6 Finans (FIN)

| ID | Gereksinim | Öncelik |
|---|---|---|
| FIN-01 | Kasa ve banka hesapları (IBAN, para birimi) tanımlanabilmeli | M |
| FIN-02 | Tahsilat ve ödeme fişi: cari, tarih, tutar, yöntem (nakit, havale/EFT, kredi kartı, çek, senet), kasa/banka | M |
| FIN-03 | Tahsilat/ödeme cari hareket ve kasa/banka hareketi üretmeli | M |
| FIN-04 | Tahsilat/ödeme bir veya birden fazla faturaya kapatılabilmeli (kısmi kapama dahil); otomatik "en eski vadeden kapat" seçeneği | M |
| FIN-05 | Faturanın açık tutarı = ödenecek tutar − kapanan tutar; açık/kısmi/kapalı durumu gösterilmeli | M |
| FIN-06 | Alınan/verilen çek ve senet portföyü: seri no, keşideci, banka, vade, tutar | S |
| FIN-07 | Çek/senet durumları: portföyde, ciro edildi, bankaya verildi, tahsil edildi, ödendi, karşılıksız, iade | S |
| FIN-08 | Kasa/banka virmanı ve masraf/gelir hareketi girilebilmeli | S |
| FIN-09 | Kasa ve banka hesap ekstresi | M |

### 5.7 Raporlama ve Aktarım (RAP)

Bkz. [§9 Raporlar](#9-raporlar).

### 5.8 Veri Geçişi (GEC)

| ID | Gereksinim | Öncelik |
|---|---|---|
| GEC-01 | Cari kartlar, ürün kartları, açılış bakiyeleri (cari, stok, kasa/banka) ve açık faturalar CSV şablonlarıyla aktarılabilmeli | S |
| GEC-02 | Aktarım önce "deneme" modunda çalışmalı, satır bazında hata raporu üretmeli, veri yazmamalı | S |
| GEC-03 | Her aktarım bir paket (batch) olarak kayıt altına alınmalı: dosya, satır sayısı, kontrol toplamı, kullanıcı | S |
| GEC-04 | Aktarım sonrası mutabakat raporu: kaynak toplamları ile sistemdeki toplamlar (cari bakiye toplamı, stok miktarı toplamı vb.) karşılaştırılmalı | S |
| GEC-05 | Hatalı paket geri alınabilmeli (paketin oluşturduğu tüm kayıtlar silinir/ters kaydedilir) | S |

### 5.9 Kullanıcı ve Güvenlik (GUV)

| ID | Gereksinim | Öncelik |
|---|---|---|
| GUV-01 | Giriş Keycloak üzerinden (OIDC); web ve mobil aynı kimlikle | M |
| GUV-02 | 2FA (TOTP — Google/Microsoft Authenticator) en azından YONETICI ve MUHASEBE rollerinde zorunlu | M |
| GUV-03 | Rol bazlı yetki: hem menü/ekran hem API seviyesinde | M |
| GUV-04 | Kritik işlemler (fatura onay/iptal, kapama, risk limiti değişikliği, geçiş geri alma) denetim kaydına (audit log) yazılmalı: kim, ne zaman, eski/yeni değer | M |

---

## 6. İş Süreçleri

### 6.1 Satış Faturası Kesme

```mermaid
flowchart TD
    A[Satış: fatura taslağı oluştur] --> B{Risk limiti aşılıyor mu?}
    B -- Evet --> B1[Uyarı / YONETICI onayı]
    B1 --> C
    B -- Hayır --> C[Muhasebe: taslağı onayla]
    C --> D{Alıcı e-Fatura mükellefi mi?}
    D -- Evet --> E[e-Fatura<br/>senaryo: TEMEL / TİCARİ]
    D -- Hayır --> F[e-Arşiv]
    E --> G[Numara + ETTN ata<br/>UBL-TR XML üret]
    F --> G
    G --> H[Stok çıkışı + cari borç hareketi]
    H --> I[Entegratöre gönder]
    I --> J{Yanıt}
    J -- Hata --> K[Durum: HATA<br/>düzelt / yeniden gönder]
    K --> I
    J -- Başarılı --> L[Durum: GÖNDERİLDİ → TESLİM EDİLDİ]
    L --> M{Ticari fatura mı?}
    M -- Hayır --> Z[Tamamlandı]
    M -- Evet --> N{Alıcı yanıtı 8 gün içinde}
    N -- Kabul / yanıt yok --> Z
    N -- Ret --> R[Durum: REDDEDİLDİ<br/>stok ve cari ters kayıt]
```

### 6.2 Gelen Fatura Kabul

```mermaid
flowchart TD
    A1[Entegratörden e-Fatura] --> IN[Gelen kutusu: YENİ]
    A2[E-posta ile PDF/XML] --> IN
    A3[Kâğıt fatura taranır] --> IN
    IN --> P[XML ayrıştır veya alanları elle gir]
    P --> M[Gönderen VKN ile cari eşleştir]
    M --> K[Otomatik kontroller<br/>mükerrer / tutar / KDV / irsaliye]
    K --> R{Kontrol sonucu}
    R -- Hata --> REV[İncelemede: Muhasebe düzeltir veya reddeder]
    R -- Geçti / Uyarı --> REV
    REV --> L{Tutar onay limitini aşıyor mu?}
    L -- Evet --> Y[YONETICI onayı]
    L -- Hayır --> D{Karar}
    Y --> D
    D -- Ret --> RJ[REDDEDİLDİ<br/>ticari e-Faturada ret yanıtı gönder]
    D -- Kabul --> AC[KABUL EDİLDİ<br/>ticari e-Faturada kabul yanıtı gönder]
    AC --> PI[Alış faturasına aktar<br/>stok girişi + cari alacak]
    PI --> DONE[KAYDA ALINDI]
```

### 6.3 Tahsilat ve Fatura Kapama

```mermaid
flowchart LR
    A[Tahsilat fişi gir] --> B[Kasa/banka hareketi<br/>+ cari alacak hareketi]
    B --> C{Kapama}
    C -- Elle --> D[Faturaları seç, tutar dağıt]
    C -- Otomatik --> E[En eski vadeden başlayarak kapat]
    D --> F[Fatura açık tutarları güncellenir]
    E --> F
    F --> G[Kalan tutar cari üzerinde<br/>avans olarak durur]
```

---

## 7. Durum Modelleri

### 7.1 Satış Faturası

```mermaid
stateDiagram-v2
    [*] --> TASLAK
    TASLAK --> ONAYLANDI: onayla
    TASLAK --> [*]: sil
    ONAYLANDI --> GONDERILDI: entegratör kabul etti
    ONAYLANDI --> HATA: gönderim hatası
    HATA --> GONDERILDI: yeniden gönder
    GONDERILDI --> TESLIM_EDILDI: alıcıya ulaştı
    TESLIM_EDILDI --> KABUL_EDILDI: ticari fatura kabul
    TESLIM_EDILDI --> REDDEDILDI: ticari fatura ret
    TESLIM_EDILDI --> IPTAL: iptal
    KABUL_EDILDI --> [*]
    REDDEDILDI --> [*]
    IPTAL --> [*]
```

### 7.2 Gelen Kutusu Belgesi

```mermaid
stateDiagram-v2
    [*] --> YENI
    YENI --> INCELEMEDE: ayrıştırıldı, kontroller çalıştı
    INCELEMEDE --> ONAY_BEKLIYOR: limit üstü
    INCELEMEDE --> KABUL_EDILDI
    INCELEMEDE --> REDDEDILDI
    ONAY_BEKLIYOR --> KABUL_EDILDI
    ONAY_BEKLIYOR --> REDDEDILDI
    KABUL_EDILDI --> KAYDA_ALINDI: alış faturasına aktarıldı
    REDDEDILDI --> [*]
    KAYDA_ALINDI --> [*]
```

### 7.3 Çek / Senet

```mermaid
stateDiagram-v2
    [*] --> PORTFOYDE: alındı
    [*] --> VERILDI: kendi çekimiz
    PORTFOYDE --> CIRO_EDILDI: tedarikçiye ciro
    PORTFOYDE --> BANKADA: tahsile verildi
    PORTFOYDE --> TAHSIL_EDILDI: elden tahsil
    BANKADA --> TAHSIL_EDILDI
    BANKADA --> KARSILIKSIZ
    PORTFOYDE --> IADE_EDILDI
    VERILDI --> ODENDI
    KARSILIKSIZ --> IADE_EDILDI
```

---

## 8. İş Kuralları

| ID | Kural |
|---|---|
| BR-01 | Bir cari için VKN/TCKN benzersizdir. Tüzel kişi için VKN (10 hane), gerçek kişi için TCKN (11 hane) zorunludur. TCKN'si bilinmeyen nihai tüketiciye e-Arşiv kesilirken `11111111111` kullanılır. |
| BR-02 | Onaylanan fatura düzenlenemez; düzeltme yalnızca iptal/iade ile yapılır. |
| BR-03 | Fatura numarası 16 karakterdir: 3 karakter seri öneki + 4 hane yıl + 9 hane sıra no (örn. `ABC2027000000001`). Numaralar seri ve yıl içinde boşluksuz ve artan sırada verilir. |
| BR-04 | Fatura tarihi, aynı serideki son faturanın tarihinden önce olamaz. |
| BR-05 | Fatura, malın teslimi/irsaliye tarihinden itibaren en geç 7 gün içinde düzenlenmelidir; aşılırsa uyarı verilir. |
| BR-06 | e-Fatura / e-Arşiv seçimi taslakta değil, **onay anında** cari kartın güncel mükellefiyet bilgisine göre yapılır. |
| BR-07 | Satır tutarı = miktar × birim fiyat − iskonto; KDV = satır tutarı × KDV oranı; tutarlar 2 ondalık basamağa yuvarlanır, yuvarlama satır bazında yapılır. |
| BR-08 | Döviz cinsinden belgelerde belge tarihindeki kur saklanır; cari hareketler hem belge dövizinde hem TL karşılığıyla tutulur. |
| BR-09 | Cari hareketler ve stok hareketleri silinmez; düzeltme ters kayıtla yapılır. |
| BR-10 | Bir faturaya kapanan toplam tutar, faturanın ödenecek tutarını aşamaz. |
| BR-11 | Ticari e-Faturaya kabul/ret yanıtı, fatura alındıktan sonra 8 gün içinde verilebilir; süre dolduğunda fatura kabul edilmiş sayılır. |
| BR-12 | Aynı tedarikçiden aynı fatura numarası veya aynı ETTN ile ikinci belge kayda alınamaz. |
| BR-13 | Gelen fatura onay limiti (varsayılan 50.000 TL) parametriktir; limit üstü belgeler YONETICI onayı gerektirir. |
| BR-14 | Stok çıkışı, parametre "negatif stoğa izin verme" açıksa depodaki miktardan fazla olamaz. |
| BR-15 | Pasif cari veya pasif ürünle yeni belge düzenlenemez. |
| BR-16 | Risk kontrolü: (güncel bakiye + portföydeki vadesi gelmemiş müşteri çekleri + yeni fatura tutarı) > risk limiti ise uyarı/engel. |
| BR-17 | e-Arşiv fatura, alıcıya iletildikten sonra en çok 8 gün (parametre) içinde iptal edilebilir; süre dolunca iade faturası düzenlenir. |
| BR-23 | Parametre değeri geçerlilik tarihiyle saklanır; geçmiş tarihli değişiklik girilemez, eski belgelerin dayandığı değer sonradan da bulunabilir. |
| BR-24 | İtirazlı işaretlenen faturaya vade hatırlatması gönderilmez. |
| BR-25 | Temel e-Fatura sistemden reddedilemez; ret, dışarıda yapılan itirazın yolu (KEP, noter, taahhütlü mektup), numarası ve tarihiyle kaydedilir. |
| BR-26 | 50.000 TL (parametre) üstündeki satış faturasını, taslağı hazırlayan veya son düzenleyen kişi onaylayamaz. |
| BR-27 | Dövizli fatura farklı kurdan kapanırsa kur farkı hesaplanıp ayrı satırda gösterilir; fatura gerekip gerekmediğine muhasebe karar verir. |
| BR-28 | Depo rolü carinin bakiye ve risk bilgisini görmez; iş listesinde tutar gösterilmez. |
| BR-29 | Son tüketim tarihi (STT) geçen parti satılamaz. Tavsiye edilen tarihi (TETT) geçen parti yalnızca yöneticinin gerekçeli kararıyla satılır. |
| BR-30 | Partiyle izlenen ürünün girişinde parti numarası ve tarih zorunludur; stokta miktar varken tarih takibi değiştirilemez. |
| BR-31 | Şubeler arası transferde stoğa yalnızca sayılan miktar girer; eksik kalan miktar açıklanana kadar açık durur. |
| BR-33 | Kendi şubesine gönderilen mal için fatura değil sevk irsaliyesi düzenlenir. |

> BR-17 ve sonrası geliştirme sırasında eklendi. BR-18–BR-22 ve BR-32 numaraları kullanılmadı.
> Her kuralın kodu ve testi: [İş Kuralı İzlenebilirliği](07-is-kurali-izlenebilirligi.md).

---

## 9. Raporlar

| ID | Rapor | Kullanıcı | Öncelik |
|---|---|---|---|
| RAP-01 | Cari ekstre (tarih aralığı, devreden bakiye ile) | Muhasebe, Satış | M |
| RAP-02 | Cari bakiye listesi (borçlu/alacaklı, vadesi geçmiş) | Muhasebe, Yönetici | M |
| RAP-03 | Alacak/borç yaşlandırma (0-30, 31-60, 61-90, 90+ gün) | Muhasebe, Yönetici | M |
| RAP-04 | Satış raporu (dönem, cari, ürün bazında; miktar ve tutar) | Satış, Yönetici | M |
| RAP-05 | Alış raporu | Muhasebe, Yönetici | M |
| RAP-06 | Anlık stok ve depo bazında stok durumu | Depo | M |
| RAP-07 | Stok hareket raporu (ürün/depo/tarih) | Depo | M |
| RAP-08 | Kasa / banka ekstresi | Muhasebe | M |
| RAP-09 | Çek/senet portföy ve vade raporu | Muhasebe | S |
| RAP-10 | e-Fatura/e-Arşiv gönderim durumu raporu (hata alanlar, yanıt bekleyenler) | Muhasebe | M |
| RAP-11 | Gelen kutusu durum raporu (yanıt süresi yaklaşanlar) | Muhasebe | M |
| RAP-12 | KDV özet raporu (dönem, oran bazında hesaplanan/indirilecek KDV) | Muhasebe | S |
| RAP-13 | Mali müşavir aktarım dosyası (dönem bazında satış/alış faturaları, tahsilat/ödemeler; Excel/CSV) | Muhasebe | S |
| RAP-14 | Yönetici panosu (ciro, tahsilat, açık alacak, kritik stok, bekleyen onaylar) | Yönetici | S |
| RAP-15 | BA/BS formu ön hazırlığı | Muhasebe | C |

Tüm raporlar ekranda görüntülenebilir ve Excel'e aktarılabilir olmalıdır.

---

## 10. Fonksiyonel Olmayan Gereksinimler

| Konu | Gereksinim |
|---|---|
| Performans | Liste ve detay ekranlarında normal yük altında (≈ 20 eşzamanlı kullanıcı) yanıt süresi < 2 sn; listeler sayfalı |
| Güvenlik | Tüm API'ler JWT ile korunur; HTTPS; rol bazlı yetki; 2FA; şifreler yalnızca Keycloak/LDAP'ta |
| Denetlenebilirlik | Kritik işlemler audit log'a; her istek trace ID ile uçtan uca izlenebilir |
| Loglama | Request/response, hata ve iş akışı logları JSON formatında OpenSearch'e |
| Veri bütünlüğü | Belge onayı ve ürettiği hareketler tek transaction'da; optimistik kilitleme ile eşzamanlı düzenleme çakışması önlenir |
| Kullanılabilirlik | Türkçe arayüz; web masaüstü tarayıcılarda, mobil Android/iOS'ta temel ekranlar |
| Taşınabilirlik | Tüm bileşenler Docker container; tek komutla (`docker compose up`) ayağa kalkar |
| Yedekleme | PostgreSQL için günlük yedek alma betiği (dokümante edilir) |

---

## 11. Varsayımlar, Kısıtlar ve Kapsam Dışı

**Varsayımlar**

- Tek şirket, tek mali yıl yapısı; şirket türü ticari işletme (mal + hizmet satışı).
- e-Fatura entegratörü ve GİB kayıtlı kullanıcı listesi sahte (mock) servislerle simüle edilir.
- Varsayılan para birimi TL; döviz kurları elle girilir.

**Kapsam dışı**

- Gerçek GİB / entegratör entegrasyonu ve mali mühür
- e-İrsaliye, e-Defter, e-SMM
- Genel muhasebe (hesap planı, yevmiye fişi, mizan) — yalnızca mali müşavire aktarım dosyası üretilir
- Sipariş/teklif yönetimi, satın alma talebi
- Maliyetlendirme (FIFO/ortalama maliyet), üretim
- Bordro, sabit kıymet
