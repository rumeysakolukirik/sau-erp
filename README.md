# ERP — Web Tabanlı Ticari Yönetim Uygulaması

Sakarya Üniversitesi 2026-2027 dönem projesi. Fatura kesme (e-Fatura / e-Arşiv), fatura kabul, cari takip, stok ve finans yönetimi.

## Teknoloji Yığını

| Katman | Teknoloji |
|---|---|
| Backend | Java 21, Spring Boot 3, Spring Data JPA, Flyway, Log4j2 |
| Web | React (Vite), React Router |
| Mobil | React Native (Expo SDK 58) — [mobile/README.md](mobile/README.md) |
| Veritabanı | PostgreSQL 16 |
| Kimlik | Keycloak + OpenLDAP (SSO, 2FA, rol bazlı yetki) |
| İş akışı | jBPM 10.2 (BPMN) |
| Loglama | Log4j2 → Kafka → OpenSearch |
| İzleme | OpenTelemetry → OpenSearch |
| Çalıştırma | Docker Compose |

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
| http://localhost:8025 | Sahte posta kutusu (mailpit): uygulamanın gönderdiği e-postalar |

### Gerçek e-posta gönderimi

Varsayılan kurulumda e-postalar dışarı çıkmaz, mailpit'e düşer. Gmail'den göndermek için:

1. `cp .env.example .env` (dosya zaten varsa `.env.example` içindeki `MAIL_*` bloğunu kopyalayın).
2. Google hesabında 2 Adımlı Doğrulama açıkken [uygulama şifresi](https://support.google.com/accounts/answer/185833) üretin.
3. `.env` içindeki `MAIL_*` satırlarını açıp doldurun. `.env` git'e girmez; şifreyi başka dosyaya yazmayın.
4. `docker compose up -d --build backend`, ardından uygulamada **Bildirim Ayarlarım** sayfasına gerçek adresinizi yazıp "Deneme e-postası gönder"e basın.

`MAIL_REDIRECT_TO` doluyken müşterilere gidenler dahil tüm e-postalar yalnızca o adrese gider; demo verisiyle çalışırken açık bırakın.

**E-postayla gelen faturalar** varsayılan olarak kapalıdır. Açmak için:

1. Gmail'de bir etiket oluşturun (ör. `Faturalar`) ve fatura e-postalarını filtreyle oraya yönlendirin. `INBOX` yazarsanız kişisel e-postalarınızdaki PDF ve XML ekleri de uygulamaya alınır.
2. `.env` içindeki `MAIL_INBOX_*` satırlarını açıp doldurun; şifre yine uygulama şifresidir.
3. `docker compose up -d --build`, ardından **Gelen Faturalar → Postadan gelenler → Şimdi oku**.

Kutu salt okunur açılır: e-postalar silinmez, taşınmaz, okundu sayılmaz.

### Deneme kullanıcıları (yalnızca geliştirme)

Kullanıcılar OpenLDAP'ta (`infra/openldap/ldif/01-erp.ldif`), roller LDAP gruplarından gelir. Hepsinin şifresi `Sifre123!`.

| Kullanıcı | Rol | 2FA |
|---|---|---|
| `yonetici` | YONETICI | Zorunlu — ilk girişte Google/Microsoft Authenticator ile QR kodu okutulur |
| `muhasebe` | MUHASEBE | Zorunlu |
| `satis` | SATIS | Yok |
| `depo` | DEPO (merkez) | Yok |
| `sube` | DEPO (yönetici bir şubeye atar: Depolar ve Şubeler ekranı) | Yok |
| `bolge` | BOLGE_MUDURU (yönetici bölgesini atar) | Zorunlu |

> `sube` ve `bolge` Sprint 16'da eklendi. Keycloak ve LDAP deneme kullanıcılarını yalnızca ilk kurulumda yükler; eski kurulumda görünmüyorlarsa kimlik verisi yeniden kurulmalıdır.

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
backend/    Spring Boot API (Java 21, Maven)
frontend/   React (Vite)
mobile/     React Native (Expo)
docs/       Analiz dokümanları
docker-compose.yml
.github/workflows/ci.yml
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
| S12 — Gerçek e-posta, Parametre Merkezi, Bugün Masası, PDF belgeler | ✅ |
| S13 — Ağırlıklı ortalama maliyet, kârlılık raporu, Kaçak Radarı | ✅ |
| S14 — Gelen fatura onayı jBPM süreciyle, onay adımları ekranı | ✅ |
| S15 — E-postayla gelen faturaların kutuya alınması (IMAP) | ✅ |
| S16 — Şube, bölge, parti ve SKT takibi | ✅ |
| S17 — Gün sonu satışı, elde kalacak miktar ve şubeler arası transfer (jBPM) | ✅ |
| S18 — Market zinciri örnek verisi ([market.mjs](e2e/market.mjs)) ve ekran düzeni | ✅ |
| S19 — Faturayı klavyeyle girme (arama kutusunda ok ve Enter, kalemde Enter, Ctrl+Enter) | ✅ |
| S20 — Bugün Masası satırında son tarih ve tek işlem düğmesi | ✅ |
