# SAU ERP — Web ve Mobil Ticari Yönetim Uygulaması

[![CI](https://github.com/rumeysakolukirik/sau-erp/actions/workflows/ci.yml/badge.svg)](https://github.com/rumeysakolukirik/sau-erp/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-orange) ![Spring Boot 3](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F) ![React](https://img.shields.io/badge/React-18-61DAFB) ![React Native](https://img.shields.io/badge/React%20Native-Expo-000) ![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-336791) ![Keycloak](https://img.shields.io/badge/Keycloak-26-4D4D4D)

Küçük ve orta ölçekli bir işletmenin fatura, cari, stok ve finans süreçlerini yöneten uçtan uca bir ERP uygulaması. Sakarya Üniversitesi 2026-2027 dönem projesidir; analiz dokümanlarından Kubernetes kurulumuna kadar tüm aşamaları kapsar.

> **In English:** A full-stack ERP for invoicing (Turkish e-Invoice / e-Archive), accounts, inventory and finance. Spring Boot 3 (Java 21) REST API, React web app and React Native mobile app, with Keycloak + LDAP SSO and TOTP 2FA, role-based access, PostgreSQL with Flyway migrations, logs and traces shipped through Kafka and OpenTelemetry to OpenSearch, GitHub Actions CI, Playwright screen tests, k6 load tests and Kubernetes manifests.

## Öne Çıkanlar

- **İş kapsamı:** satış faturası ve e-Fatura / e-Arşiv gönderimi (mock entegratör), gelen fatura kutusu ve tutara göre onay akışı, cari kartlar ve ekstre, stok ve irsaliye, kasa / banka / tahsilat / ödeme / çek-senet, raporlar ve yönetici panosu, CSV ile veri geçişi.
- **Güvenlik:** Keycloak + OpenLDAP ile tek oturum (OIDC), yönetici ve muhasebe rollerine zorunlu TOTP 2FA, JWT ile rol bazlı yetkilendirme, denetim kaydı (audit), UBL XML ayrıştırmada XXE koruması.
- **Gözlemlenebilirlik:** Log4j2 ECS JSON logları Kafka üzerinden, OpenTelemetry trace ve metrikleri OTel Collector üzerinden OpenSearch'e akar. Her hata mesajındaki iz numarasıyla isteğin logu ve trace'i bulunur.
- **Kalite ve DevOps:** GitHub Actions'ta backend, web, mobil ve Kubernetes (kind) işleri; Playwright ile gerçek tarayıcıda ekran turu; k6 yük testi; Flyway ile sürümlenmiş veritabanı şeması.
- **Dokümantasyon:** iş analizi, veritabanı şeması (ER), teknik analiz, API listesi ve CI/CD dokümanları `docs/` altında.

## Mimari

```mermaid
flowchart LR
    WEB[React Web] -- REST + JWT --> API[Spring Boot API]
    MOB[React Native] -- REST + JWT --> API
    WEB -. OIDC .-> KC[Keycloak]
    MOB -. OIDC .-> KC
    KC --> LDAP[(OpenLDAP)]
    API --> DB[(PostgreSQL)]
    API --> MOCK[Mock e-Fatura entegratörü]
    API -- loglar --> KAFKA[Kafka] --> OS[(OpenSearch)]
    API -- trace / metrik --> OTEL[OTel Collector] --> OS
```

Ayrıntılar için [Teknik Analiz Dokümanı](docs/03-teknik-analiz-dokumani.md).

## Teknoloji Yığını

| Katman | Teknoloji |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Data JPA (Hibernate), Flyway, Log4j2 |
| Web | React 18, React Router 6, Vite |
| Mobil | React Native (Expo SDK 58), React Navigation 7 ([mobile/README.md](mobile/README.md)) |
| Veritabanı | PostgreSQL 16 |
| Kimlik | Keycloak 26 + OpenLDAP (OIDC, TOTP 2FA, rol bazlı yetki) |
| İş akışı | Durum makinesi tabanlı onay akışı (jBPM'e geçişe hazır arayüz) |
| Loglama ve izleme | Log4j2 → Kafka → OpenSearch, OpenTelemetry → OpenSearch |
| Test | JUnit 5, Spring Boot Test, Vitest, Playwright, k6 |
| Çalıştırma | Docker Compose, Kubernetes (Kustomize, kind) |
| CI | GitHub Actions |

## Dokümanlar

| Doküman | Açıklama |
|---|---|
| [Yol Haritası](docs/00-yol-haritasi.md) | Sprint planı, önceliklendirme, riskler |
| [İş Analiz Dokümanı](docs/01-is-analiz-dokumani.md) | Roller, gereksinimler, süreçler, iş kuralları, raporlar |
| [Veritabanı Şeması](docs/02-veritabani-semasi.md) | ER diyagramları, tasarım ilkeleri, kısıtlar |
| [Teknik Analiz Dokümanı](docs/03-teknik-analiz-dokumani.md) | Mimari, katmanlar, API standartları, güvenlik, loglama, test, CI/CD |
| [DevOps: CI/CD, Kubernetes, Performans](docs/05-devops-ci-cd.md) | CI hattı, CD tasarımı, Kubernetes manifestleri, k6 yük testi |
| [API Endpoint Listesi](docs/04-api-endpoint-listesi.md) | Uç noktalar, parametreler, örnek yanıtlar |

## Çalıştırma

Gereken: Docker Desktop.

```bash
docker compose up -d --build
```

| Adres | Ne |
|---|---|
| http://localhost:3000 | Web uygulaması (Keycloak girişine yönlendirir) |
| http://localhost:8080/swagger-ui | API belgesi |
| http://localhost:8080/actuator/health | Sağlık kontrolü |
| http://localhost:8180 | Keycloak yönetim konsolu (`admin` / `admin`) |

### Deneme kullanıcıları (yalnızca geliştirme)

Kullanıcılar OpenLDAP'ta (`infra/openldap/ldif/01-erp.ldif`), roller LDAP gruplarından gelir. Hepsinin şifresi `Sifre123!`.

| Kullanıcı | Rol | 2FA |
|---|---|---|
| `yonetici` | YONETICI | Zorunlu — ilk girişte Google/Microsoft Authenticator ile QR kodu okutulur |
| `muhasebe` | MUHASEBE | Zorunlu |
| `satis` | SATIS | Yok |
| `depo` | DEPO | Yok |

> Apple Silicon (M1/M2/M3) Mac'lerde OpenLDAP imajı yalnızca amd64 olduğu için emülasyonla çalışır; ilk açılış birkaç dakika sürebilir.

### Gözlemlenebilirlik (loglar, trace'ler, metrikler → OpenSearch)

```bash
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d --build
```

| Adres | Ne |
|---|---|
| http://localhost:5601 | OpenSearch Dashboards — Discover (`erp-logs-*`, `erp-metrics-*`), Observability → Trace analytics |

Her API yanıtındaki `X-Trace-Id` (arayüzde hata mesajındaki "İz no") ile Dashboards'ta o isteğin logları ve trace'i bulunur.

Docker'sız geliştirme ve testler için bkz. [Teknik Analiz §11](docs/03-teknik-analiz-dokumani.md#11-geliştirme-ortamı).

## Proje Yapısı

```
backend/     Spring Boot API (Java 21, Maven), modül bazlı paketler: invoice, inbox, party, stock, finance, report...
frontend/    React web uygulaması (Vite)
mobile/      React Native mobil uygulama (Expo)
infra/       Keycloak realm, OpenLDAP kullanıcıları, gözlemlenebilirlik ayarları
k8s/         Kubernetes manifestleri
e2e/         Playwright ekran turu
perf/        k6 yük testleri
demo-data/   Veri geçişi için örnek CSV dosyaları
docs/        Analiz ve tasarım dokümanları
```

## Durum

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
| S9 — Raporlar, yönetici panosu, mali müşavir paketi, veri geçişi ([demo-data](demo-data/README.md)) | ✅ |
| S10 — Mobil uygulama (React Native) | ✅ |
| S11 — Ekstralar: Kubernetes (kind), k6 yük testi, liste sanallaştırma, CI/CD dokümanı ([docs/05](docs/05-devops-ci-cd.md)) | ✅ |
