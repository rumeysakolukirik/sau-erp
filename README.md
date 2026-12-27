# SAÜ ERP

[![CI](https://github.com/rumeysakolukirik/sau-erp/actions/workflows/ci.yml/badge.svg)](https://github.com/rumeysakolukirik/sau-erp/actions/workflows/ci.yml)

**Yalnızca kaydetmez: kaçağı bulur, kanıtını gösterir, çözümünü hazırlar.**

Fatura, cari, stok ve finans işlerini yöneten web ve mobil ERP uygulaması. Sakarya Üniversitesi 2026-2027 dönem projesi.

> **In English:** An ERP for invoicing (Turkish e-Invoice / e-Archive), accounts, inventory and finance that also looks for money leaks, such as stock that will expire before it sells, and proposes a fix. Spring Boot, React, React Native, PostgreSQL, Keycloak, jBPM.

## Bir örnek: 75 koli yoğurt

Örnek firma, bir merkez deposu ve beş şubesi olan bir market zinciri.

1. Serdivan şubesinde 120 koli yoğurt var. Günde 5 koli satılıyor, son güne 9 gün kaldı. **75 koli elde kalacak: 11.250 TL kayıp.**
2. Kaçak Radarı bunu tarih geçmeden bulur ve hesabını gösterir.
3. Sistem, aynı yoğurdu günde 10 koli satan Adapazarı şubesine 70 koli göndermeyi önerir.
4. Bölge müdürü onaylar, mal sevk edilir, iki şubenin stoğu güncellenir. **10.500 TL'lik mal kurtulur.**

![Transfer önerisi: 70 kolinin hesabı ve onay düğmesi](docs/img/ekranlar/transfer-onerisi.png)

## Ekranlar

| Bugün Masası: sıradaki işler | Kaçak Radarı: kayıp ve kanıtı |
|---|---|
| ![Bugün Masası](docs/img/ekranlar/bugun-masasi.png) | ![Kaçak Radarı](docs/img/ekranlar/kacak-radari.png) |

**Bayi markete kesilen fatura**

![Bayi faturası](docs/img/ekranlar/bayi-faturasi.png)

Ekranlardaki firmalar ve tutarlar örnektir.

## Neler çalışıyor?

- **Fatura kesme:** e-Fatura ve e-Arşiv, PDF, müşteriye e-posta. Durumu kendiliğinden izlenir; yanıt gelmezse fatura iki kez gitmesin diye önce sorgulanır. Gerçek entegratör yerine deneme entegratörü kullanılır.
- **Fatura kabul:** elle, dosyayla veya e-postayla gelen fatura; otomatik kontroller ve jBPM ile adım adım onay.
- **Cari ve finans:** ekstre, risk limiti, tahsilat, ödeme, kasa, banka, çek ve senet, yaşlandırma, TCMB'den günlük döviz kuru, dövizli faturada kur farkı.
- **Stok:** irsaliye, ağırlıklı ortalama maliyet, parti ve son kullanma tarihi, şubeler arası transfer.
- **Kaçak Radarı:** faturası kesilmeyen irsaliye, sessiz zam, zararına satış ve tarihi yaklaşan stok dahil dokuz kural.
- **Neden bu rakam?** Bakiye, stok, maliyet ve kârın yanındaki bağlantı, rakamı oluşturan hareketleri belgesi ve onaylayanıyla gösterir.
- **Yönetim:** Bugün Masası, Parametre Merkezi, raporlar, CSV ile veri geçişi.
- **Mobil:** cari, stok, barkod okutma, tahsilat ve fatura onayı.
- **Güvenlik:** tek oturum, iki adımlı doğrulama, role göre yetki.

## Sırada ne var?

Bunlar planlandı, henüz kodda yok: merkezden fiyat değişikliği, teklif ve sipariş, ürün geri çağırma, yapay zekâ asistanı.

## Çalıştırma

Gereken: Docker Desktop.

```bash
docker compose up -d --build
```

Web uygulaması http://localhost:3000 adresinde açılır. En hızlı deneme için `satis` kullanıcısı ve `Sifre123!` şifresiyle girin; bu kullanıcılar yalnızca geliştirme içindir. İlk kurulumda veritabanı boştur, örnek veriler için bkz. [demo-data](demo-data/README.md).

Diğer kullanıcılar, Gmail ayarı ve log izleme: [Kurulum ve Ayarlar](docs/06-kurulum.md).

## Teknoloji

| Katman | Teknoloji |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Data JPA, Flyway |
| İş akışı | jBPM 10.2 (BPMN) |
| Web | React 18, Vite |
| Mobil | React Native, Expo SDK 58 ([mobile](mobile/README.md)) |
| Veritabanı | PostgreSQL 16 |
| Kimlik | Keycloak, OpenLDAP |
| Log ve izleme | Log4j2, Kafka, OpenTelemetry, OpenSearch |
| Test | JUnit 5, Testcontainers, Vitest, Playwright, k6 |
| Çalıştırma | Docker Compose, Kubernetes, GitHub Actions |

```mermaid
flowchart LR
    WEB[React web] --> API[Spring Boot API + jBPM]
    MOB[React Native] --> API
    WEB -. giriş .-> KC[Keycloak]
    MOB -. giriş .-> KC
    KC --> LDAP[(OpenLDAP)]
    API --> DB[(PostgreSQL)]
    API --> ENT[Deneme e-Fatura entegratörü]
    API -- loglar --> KAFKA[Kafka] --> OS[(OpenSearch)]
    API -- izler --> OTEL[OpenTelemetry] --> OS
```

## Belgeler

| Belge | İçerik |
|---|---|
| [Yol Haritası](docs/00-yol-haritasi.md) | Sprint planı ve durumu |
| [İş Analizi](docs/01-is-analiz-dokumani.md) | Roller, gereksinimler, iş kuralları (ilk sürüm) |
| [Veritabanı Şeması](docs/02-veritabani-semasi.md) | Tablolar, ilişkiler, kısıtlar |
| [Teknik Analiz](docs/03-teknik-analiz-dokumani.md) | Mimari, güvenlik, süreçler, test |
| [API Listesi](docs/04-api-endpoint-listesi.md) | Uç noktalar ve örnek yanıtlar |
| [DevOps](docs/05-devops-ci-cd.md) | CI, Kubernetes, yük testi |
| [Kurulum ve Ayarlar](docs/06-kurulum.md) | Kullanıcılar, e-posta, log izleme |
| [İş Kuralı İzlenebilirliği](docs/07-is-kurali-izlenebilirligi.md) | Her kuralın kodu ve testi |

## Klasörler

```
backend/     Spring Boot API             k8s/         Kubernetes dosyaları
frontend/    React web uygulaması        e2e/         Playwright ekran turu
mobile/      React Native uygulaması     perf/        k6 yük testleri
infra/       Keycloak, LDAP, izleme      demo-data/   Örnek veriler
docs/        Analiz ve tasarım belgeleri
```
