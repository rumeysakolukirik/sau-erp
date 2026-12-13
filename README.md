# ERP — Web Tabanlı Ticari Yönetim Uygulaması

Sakarya Üniversitesi 2026-2027 dönem projesi. Fatura kesme (e-Fatura / e-Arşiv), fatura kabul, cari takip, stok ve finans yönetimi.

## Teknoloji Yığını

| Katman | Teknoloji |
|---|---|
| Backend | Java 21, Spring Boot 3, Spring Data JPA, Flyway, Log4j2 |
| Web | React (Vite), React Router |
| Mobil | React Native (Expo) |
| Veritabanı | PostgreSQL 16 |
| Kimlik | Keycloak + OpenLDAP (SSO, 2FA, rol bazlı yetki) |
| İş akışı | jBPM |
| Loglama | Log4j2 → Kafka → OpenSearch |
| İzleme | OpenTelemetry → OpenSearch |
| Çalıştırma | Docker Compose |

## Dokümanlar

| Doküman | Açıklama |
|---|---|
| [Yol Haritası](docs/00-yol-haritasi.md) | Sprint planı, önceliklendirme, riskler |
| [İş Analiz Dokümanı](docs/01-is-analiz-dokumani.md) | Roller, gereksinimler, süreçler, iş kuralları, raporlar |
| [Veritabanı Şeması](docs/02-veritabani-semasi.md) | ER diyagramları, tasarım ilkeleri, kısıtlar |
| Teknik Analiz Dokümanı | *S1'de eklenecek* |
| API Endpoint Listesi | *Geliştirmeyle birlikte güncellenecek* |

## Durum

Sprint 0 — analiz ve tasarım. Kod iskeleti Sprint 1'de eklenecek.
