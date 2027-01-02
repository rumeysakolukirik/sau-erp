# ERP Projesi — Yol Haritası (İlerleme Taslağı)

> Sakarya Üniversitesi 2026-2027 · Sürüm 0.1 · 13 Aralık 2026
>
> Tarihler, final teslimin **Mayıs 2027 sonu** olduğu varsayımıyla planlanmıştır. Resmi teslim tarihleri netleşince sprint sınırları kaydırılmalıdır.

## 1. Yaklaşım

- **İki haftalık sprintler.** Her sprint sonunda `docker compose up` ile çalışan, demo edilebilir bir sürüm.
- **Önce dikey dilim:** Bir modül tam bitirilir (veritabanı → API → web ekranı → test), sonra diğerine geçilir. Altyapı bileşenleri (Keycloak, OpenSearch, OTel) ihtiyaç duyulduğu sprintte eklenir; ilk günden hepsini kurup uğraşmak yerine çekirdek iş akışı önceliklidir.
- **Bağımlılık sırası:** Kimlik → Tanımlar/Cari → Stok → Satış faturası → Fatura kabul → Finans → Raporlar. Fatura, cari ve stoğa; finans, faturaya; raporlar hepsine bağlıdır.
- **e-Fatura entegratörü sahte (mock) servistir.** Gerçek GİB/entegratör bağlantısı kapsam dışıdır; UBL-TR XML üretimi ve durum takibi gerçeğe uygun yapılır.

## 2. Sprint Planı

| Sprint | Tarih | Hedef | Çıktı |
|---|---|---|---|
| **S0** | 14–27 Ara | Analiz ve tasarım | Yol haritası, İş Analiz Dokümanı, veritabanı şeması (V1 migration), GitHub reposu |
| **S1** | 28 Ara–10 Oca | Teknik temel | Teknik Analiz Dokümanı (mimari), monorepo iskeleti, Spring Boot + React + PostgreSQL + Flyway, `docker-compose.yml`, standart API yanıt formatı, global exception handler, CI (build + test) |
| **S2** | 11–24 Oca | Kimlik ve yetki | Keycloak + OpenLDAP container'ları, realm/rol tanımları, TOTP ile 2FA, backend JWT doğrulama, React giriş/çıkış, rol bazlı menü |
| **S3** | 25 Oca–7 Şub | Tanımlar + Cari | Birim, KDV, döviz, şirket bilgileri; cari kart CRUD, adres/iletişim, VKN/TCKN doğrulama, cari hareket ve bakiye, risk limiti |
| **S4** | 8–21 Şub | Stok | Ürün/hizmet kartı, depo, stok hareketleri, giriş/çıkış irsaliyesi, depolar arası transfer, anlık stok |
| **S5** | 22 Şub–7 Mar | Fatura kesme | Satış faturası, numara serileri, e-Fatura/e-Arşiv otomatik seçimi, UBL-TR XML, mock entegratöre gönderim, durum takibi, iade faturası |
| **S6** | 8–21 Mar | Fatura kabul | Gelen kutusu (e-Fatura / e-posta / kâğıt), otomatik kontroller, jBPM onay akışı, kabul/ret yanıtı, alış faturasına aktarım |
| **S7** | 22 Mar–4 Nis | Finans | Kasa/banka hesapları, tahsilat/ödeme, çek/senet portföyü, fatura kapama, açık bakiye ve vade takibi, mutabakat |
| **S8** | 5–18 Nis | Gözlemlenebilirlik | Log4j2 JSON → Kafka → OpenSearch, OTel Java agent + Collector, trace ID'nin loglara eklenmesi, OpenSearch Dashboards panoları |
| **S9** ✅ | 19 Nis–2 May | Raporlar + Geçiş | Yönetim raporları, cari ekstre, yaşlandırma, stok raporları, mali müşavir aktarım dosyası, CSV ile veri geçişi + mutabakat raporu |
| **S10** | 3–16 May | Mobil | React Native (Expo): giriş, cari/ürün/fatura listeleme ve detay, stok sorgu, gelen fatura onayı |
| **S11** ✅ | 17–30 May | Kalite ve teslim | Unit/integration test tamamlama (Testcontainers), performans ölçümü (< 2 sn), API endpoint listesi (OpenAPI), CI/CD dokümanı, sunum |

> **Not:** S2, ocak sınav dönemine denk gelir; kapsam gerekirse S3'e taşınabilir. S8 (gözlemlenebilirlik) bağımsızdır; ekip büyükse S5–S7 ile paralel yürütülebilir.

## 3. Önceliklendirme (MoSCoW)

| Öncelik | Kapsam |
|---|---|
| **Must** | Giriş + roller + 2FA, cari kart ve hareketleri, ürün/depo/stok hareketi, satış faturası (e-Fatura/e-Arşiv ayrımı + mock gönderim), gelen fatura kabul/ret, tahsilat/ödeme + kapama, temel raporlar, Docker Compose, loglama → OpenSearch, OTel trace |
| **Should** | İrsaliye, çek/senet, mutabakat, jBPM onay akışı, mobil uygulama, mali müşavir aktarımı, veri geçişi |
| **Could** | Döviz kuru otomatik çekme (yapıldı, S31), e-posta ile gelen faturaların otomatik okunması, BA/BS formu, gelişmiş panolar |
| **Won't** (bu dönem) | Gerçek GİB/entegratör bağlantısı, e-İrsaliye, e-Defter, çoklu şirket, maliyet muhasebesi, tam hesap planı (yevmiye) |

## 4. Repo Yapısı (hedef)

```
erp/
├── backend/            Spring Boot (Java 21, Maven)
├── frontend/           React (Vite)
├── mobile/             React Native (Expo)
├── infra/
│   ├── keycloak/       realm export, LDAP ayarları
│   ├── opensearch/     index şablonları, panolar
│   ├── otel/           collector yapılandırması
│   └── kafka/
├── docs/               analiz dokümanları, ER diyagramı, API listesi
├── docker-compose.yml
└── .github/workflows/  CI
```

## 5. Tamamlanma Kriteri (Definition of Done)

Bir iş kalemi şu durumda "bitti" sayılır:

1. Flyway migration'ı ve JPA entity'leri yazıldı.
2. REST endpoint'leri standart yanıt formatına uyuyor ve rol kontrolü var.
3. Service katmanı için unit test, kritik akışlar için integration test var.
4. Web ekranı çalışıyor ve backend'e bağlı.
5. İş akışı ve hata logları anlamlı seviyede yazılıyor.
6. API endpoint listesi güncellendi.
7. `main` dalına PR ile birleştirildi ve CI yeşil.

## 6. Riskler

| Risk | Etki | Önlem |
|---|---|---|
| Altyapı bileşenleri çok fazla (Keycloak, LDAP, Kafka, OpenSearch, OTel, jBPM) ve bilgisayarda bellek yetmeyebilir | Yüksek | Compose profilleri: `core` (db+backend+frontend+keycloak) günlük geliştirme için, `observability` ve `workflow` gerektiğinde |
| UBL-TR XML karmaşıklığı | Orta | Yalnızca zorunlu alanlar; GİB örnek XML'leri referans alınır |
| jBPM öğrenme eğrisi | Orta | Önce durum makinesiyle (status alanı) yapılır, jBPM tek akış (fatura kabul onayı) için eklenir |
| Kapsam büyümesi | Yüksek | MoSCoW listesine bağlı kalınır, "Could" kalemler yalnızca "Must" bitince |

## Sprint Durumu

| Sprint | Durum |
|---|---|
| S0 — Analiz ve tasarım | ✅ |
| S1 — Teknik temel (iskelet, Compose, CI) | ✅ |
| S2 — Keycloak, 2FA, roller | ✅ |
| S3 — Cari kartlar, hareketler, ekstre | ✅ |
| S4 — Stok ve irsaliye | ✅ |
| S5 — Satış faturası, e-Fatura/e-Arşiv | ✅ |
| S6 — Fatura kabul (gelen kutusu, onay akışı) | ✅ |
| S7 — Finans (kasa, banka, tahsilat, ödeme, çek/senet, kapama, mutabakat) | ✅ |
| S8 — Loglama → Kafka → OpenSearch, OpenTelemetry trace ve metrik | ✅ |
| S9 — Raporlar, yönetici panosu, mali müşavir paketi, veri geçişi ([demo-data](../demo-data/README.md)) | ✅ |
| S10 — Mobil uygulama (React Native) | ✅ |
| S11 — Ekstralar: Kubernetes (kind), k6 yük testi, liste sanallaştırma, CI/CD dokümanı ([docs/05](05-devops-ci-cd.md)) | ✅ |
| S12 — Gerçek e-posta, Parametre Merkezi, Bugün Masası, PDF belgeler | ✅ |
| S13 — Ağırlıklı ortalama maliyet, kârlılık raporu, Kaçak Radarı | ✅ |
| S14 — Gelen fatura onayı jBPM süreciyle, onay adımları ekranı | ✅ |
| S15 — E-postayla gelen faturaların kutuya alınması (IMAP) | ✅ |
| S16 — Şube, bölge, parti ve SKT takibi | ✅ |
| S17 — Gün sonu satışı, elde kalacak miktar ve şubeler arası transfer (jBPM) | ✅ |
| S18 — Market zinciri örnek verisi ([market.mjs](../e2e/market.mjs)) ve ekran düzeni | ✅ |
| S19 — Faturayı klavyeyle girme (arama kutusunda ok ve Enter, kalemde Enter, Ctrl+Enter) | ✅ |
| S20 — Bugün Masası satırında son tarih ve tek işlem düğmesi | ✅ |
| S21 — Kısa README, ayrı kurulum belgesi ([docs/06](06-kurulum.md)) | ✅ |
| S22 — Arayüz: sayfa başına paket, sayfa hatasında çalışan menü, Ctrl+K araması, kısa bildirim, koyu tema | ✅ |
| S23 — Entegratör simülasyonu: durumun kendiliğinden sorgulanması ve yanıt gelmemesi ([docs/03](03-teknik-analiz-dokumani.md)) | ✅ |
| S24 — "Neden bu rakam?": cari bakiye, stok, maliyet ve kârdan kaynak hareketlere inme | ✅ |
| S25 — Dövizli tahsilat ve ödemede kur farkı, muhasebe kararı (BR-27) | ✅ |
| S26 — Satış rolü ürün kartında alış fiyatını görmez (MAL-03) | ✅ |
| S27 — Kaydedilmemiş fatura için çıkış uyarısı, fatura formunda `useReducer` | ✅ |
| S28 — Tahsilatın iki kez yazılmaması (`Idempotency-Key`), eşzamanlı kapamada fiş kilidi, `PaymentAllocationService` | ✅ |
| S29 — Çek/senet testleri: iptal, arama, hesap seçimi, yanlış durum ve dövizli karşılıksız çek (`ChequeServiceIntegrationTest`) | ✅ |
| S30 — İptal veya iade edilen çekin yeniden girilebilmesi, ciro iptalinde eski hamilin silinmesi (V17) | ✅ |
| S31 — TCMB günlük döviz kuru: kendiliğinden alma, belge tarihine göre öneri, elle giriş açık (`ExchangeRateService`) | ✅ |
| S32 — Gerçek entegratöre hazırlık: kabul/ret yanıtı kuyruğu (V18), mükellef sorgusunda "ulaşılamadı", bağlantı ayarları ([docs/03](03-teknik-analiz-dokumani.md)) | ✅ |
| S33 — İşletim: tek kopyada çalışan zamanlanmış görevler (ShedLock, V19), kullanıcı başına istek sınırı, posta ve entegratör sağlık göstergeleri ([docs/03](03-teknik-analiz-dokumani.md)) | ✅ |
| S34 — Virman, elle cari hareket ve stok girişinin iki kez yazılmaması (`Idempotency-Key`) | ✅ |
| S35 — `InvoiceLifecycleService`'in onay ve iptal servislerine ayrılması (davranış aynı) | ✅ |
| S36 — Tanımlar ekranı: şirket bilgisi, birim ve KDV oranı ekrandan değişir, kesilmiş belgeler etkilenmez (TAN-01, TAN-02, TAN-03; V20) | ✅ |
| S37 — Küçük sorunlar: kasadan eşzamanlı çıkış kilidi, iadenin yaşlandırma, cari kart, Bugün Masası ve radarda düşülmesi, bağlantı kesilince Türkçe mesaj ([docs/03](03-teknik-analiz-dokumani.md)) | ✅ |
