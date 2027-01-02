# Teknik Analiz Dokümanı

> Sakarya Üniversitesi 2026-2027 · Sürüm 0.1 · 13 Aralık 2026
>
> İlgili dokümanlar: [İş Analiz](01-is-analiz-dokumani.md) · [Veritabanı Şeması](02-veritabani-semasi.md) · [API Endpoint Listesi](04-api-endpoint-listesi.md)

## 1. Mimari Genel Bakış

Uygulama, her bileşeni ayrı bir Docker container'ında çalışan, REST ile haberleşen katmanlı bir full-stack mimaridir.

```mermaid
flowchart LR
    subgraph İstemciler
        WEB[React Web<br/>nginx :3000]
        MOB[React Native<br/>mobil]
    end

    subgraph Kimlik
        KC[Keycloak :8180]
        LDAP[(OpenLDAP)]
        KC --> LDAP
    end

    subgraph Uygulama
        API[Spring Boot API :8080]
        BPM[jBPM]
        MOCK[Mock e-Fatura<br/>entegratörü]
    end

    DB[(PostgreSQL :5432)]

    subgraph Gözlemlenebilirlik
        KAFKA[Kafka]
        OTEL[OTel Collector]
        OS[(OpenSearch)]
        OSD[OpenSearch<br/>Dashboards]
    end

    WEB -- REST /api/v1 + JWT --> API
    MOB -- REST /api/v1 + JWT --> API
    WEB -. OIDC giriş .-> KC
    MOB -. OIDC giriş .-> KC
    API -. JWT doğrulama (JWKS) .-> KC
    API --> DB
    API --> BPM
    API --> MOCK
    API -- Log4j2 JSON --> KAFKA --> OS
    API -- OTLP trace/metrik --> OTEL --> OS
    OS --> OSD
```

| Bileşen | Teknoloji | Sprint | Durum |
|---|---|---|---|
| Backend API | Java 21, Spring Boot 3.5, Spring Data JPA (Hibernate), Flyway | S1 | ✅ iskelet |
| Web | React 18, React Router 6, Vite, Context API | S1 | ✅ iskelet |
| Veritabanı | PostgreSQL 16 | S0–S1 | ✅ V1 şema |
| Kimlik | Keycloak 26 + OpenLDAP; OIDC, TOTP 2FA | S2 | ✅ |
| İş akışı | jBPM 10.2 (Apache KIE), backend içinde | S14 | ✅ |
| Loglama | Log4j2 (ECS JSON) → Kafka → Data Prepper → OpenSearch | S8 | ✅ |
| İzleme | Micrometer Tracing (OpenTelemetry) + OTLP metrik → OTel Collector → Data Prepper → OpenSearch | S8 | ✅ |
| Mobil | React Native (Expo SDK 58), React Navigation 7 | S10 | ✅ |
| CI | GitHub Actions | S1 | ✅ |

## 2. Backend Mimarisi

### 2.1 Katmanlar

```mermaid
flowchart TB
    C["Controller (web)<br/>HTTP ↔ DTO, @Valid, ApiResponse zarfı"] --> S["Service<br/>iş kuralları, @Transactional, yetki kontrolü"]
    S --> R["Repository<br/>Spring Data JPA"]
    R --> E["Entity (domain)<br/>JPA eşlemesi"]
    E --> DB[(PostgreSQL)]
    X["GlobalExceptionHandler"] -.-> C
    F["RequestLoggingFilter<br/>requestId + istek logu"] -.-> C
```

| Katman | Sorumluluk | Yapmaması gereken |
|---|---|---|
| **Controller** | URL eşleme, girdi doğrulama (`@Valid`), DTO dönüşümü, `ApiResponse` ile sarma | İş kuralı, repository çağrısı |
| **Service** | İş kuralları (BR-xx), transaction sınırı, belge → hareket üretimi, domain log'ları | HTTP nesneleri (`HttpServletRequest` vb.) |
| **Repository** | Veri erişimi, sorgular | İş kuralı |
| **Entity** | Tablo eşlemesi, basit tutarlılık metotları | Controller'a doğrudan dönmek (her zaman DTO) |

### 2.2 Paket Yapısı (modül bazlı)

Her iş modülü kendi katmanlarını içerir; modüller arası erişim yalnızca **service** üzerinden yapılır.

```
com.sau.erp
├── ErpApplication
├── common
│   ├── api          ApiResponse, ApiError, PageResponse
│   ├── exception    ErrorCode, BusinessException, NotFoundException, GlobalExceptionHandler
│   ├── logging      RequestLoggingFilter, RequestContext
│   ├── config       OpenAPI (Swagger) ayarları
│   └── security     SecurityConfig, Keycloak rol dönüştürücü, 401/403 yanıtları
├── user             Oturumdaki kullanıcı (/me), app_user eşitlemesi (S2)
├── definition       Birim, KDV, para birimi        ← S1 örnek modül
│   ├── domain  ├── repository  ├── service  ├── dto  └── web
├── party            Cari kart, hareket, ekstre, risk, e-Fatura sorgusu (S3)
├── audit            Denetim kaydı (audit_log)
├── stock            Ürün, depo, stok hareketi, transfer, irsaliye, negatif stok kontrolü (S4)
├── invoice          Satış faturası, tutar hesabı, numara serisi, UBL-TR, mock entegratör, iade (S5)
├── inbox            Gelen kutusu, UBL okuma, kontroller, onay akışı, alış faturası (S6)
├── attachment       Dosya yükleme / indirme
├── finance          Kasa/banka, tahsilat/ödeme, fatura kapama, çek/senet, yaşlandırma, mutabakat (S7)
├── report           Raporlar, aktarım (S9)
└── migration        Veri geçişi (S9)
```

### 2.3 Yapılandırma ve Profiller

| Dosya / profil | Kullanım |
|---|---|
| `application.yml` | Ortak ayarlar. Bağlantı bilgileri ortam değişkenlerinden (`DB_URL`, `DB_USER`, `DB_PASSWORD`) okunur |
| `dev` | IDE'den yerel çalışma: okunabilir loglar, SQL DEBUG |
| `test` | Testler: okunabilir loglar |
| `docker` (ve profil yok) | Container: ECS JSON loglar |

Gizli bilgiler repoya girmez; `.env` dosyası `.gitignore`'dadır, örnek değerler `.env.example`'dadır.

### 2.4 Veritabanı Erişimi

- Şemayı yalnızca **Flyway** yönetir (`db/migration/V{n}__aciklama.sql`). Hibernate `ddl-auto: validate` ile çalışır; entity ile tablo uyuşmazsa uygulama açılmaz. Bu, CI'da her derlemede kontrol edilir.
- `open-in-view: false`: lazy ilişkiler controller'da yüklenemez, service katmanında DTO'ya çevrilir.
- Eşzamanlılık: `@Version` (optimistik kilit) → çakışmada `409 CONCURRENT_UPDATE`. Numara serisi ve fatura kapama gibi sayaç/limit işlemlerinde `SELECT … FOR UPDATE`.
- Tasarım ilkeleri için bkz. [Veritabanı Şeması](02-veritabani-semasi.md), "Tasarım İlkeleri" bölümü.

## 3. API Standartları

### 3.1 Genel Kurallar

| Konu | Kural |
|---|---|
| Temel yol | `/api/v1/...` (sürüm URL'de) |
| Kaynak adları | Çoğul, kebab-case, İngilizce: `/api/v1/parties`, `/api/v1/vat-rates` |
| Metotlar | `GET` okuma, `POST` oluşturma, `PUT` tam güncelleme, `PATCH` kısmi, `DELETE` silme/pasifleştirme |
| Durum geçişleri | Eylem alt yolu: `POST /api/v1/invoices/{id}/approve`, `.../send`, `.../cancel` |
| Sayfalama | `?page=0&size=20&sort=issueDate,desc` → `PageResponse` |
| Tarih / para | Tarih ISO-8601 (`2027-01-15`), tutarlar JSON number (backend'de `BigDecimal`) |
| Belgeleme | OpenAPI 3 — `/swagger-ui` ve `/api-docs` |
| İzlenebilirlik | Her yanıtta `X-Request-Id` başlığı; istemci gönderirse aynısı kullanılır |

### 3.2 Yanıt Formatı

Başarılı:

```json
{
  "success": true,
  "data": { "id": 1, "code": "ADET", "name": "Adet", "ublCode": "C62" },
  "requestId": "3f1c9a2e-7b1d-4c55-9a0e-1f2b3c4d5e6f",
  "timestamp": "2027-01-15T09:30:12.345Z"
}
```

Hatalı:

```json
{
  "success": false,
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Gönderilen bilgiler geçersiz",
    "details": [ { "field": "taxId", "message": "VKN 10 haneli olmalıdır" } ]
  },
  "requestId": "3f1c9a2e-7b1d-4c55-9a0e-1f2b3c4d5e6f",
  "timestamp": "2027-01-15T09:30:12.345Z"
}
```

### 3.3 Hata Kodları

| `error.code` | HTTP | Ne zaman |
|---|---|---|
| `VALIDATION_ERROR` | 400 | `@Valid` / Bean Validation hatası (alan bazlı `details` ile) |
| `BAD_REQUEST` | 400 | Okunamayan JSON, yanlış tipte parametre, desteklenmeyen metot |
| `UNAUTHORIZED` | 401 | Token yok / geçersiz (S2) |
| `FORBIDDEN` | 403 | Rol yetkisi yok (S2) |
| `NOT_FOUND` | 404 | Kayıt veya uç nokta yok |
| `CONFLICT` | 409 | Benzersizlik / yabancı anahtar ihlali |
| `CONCURRENT_UPDATE` | 409 | Optimistik kilit çakışması |
| `BUSINESS_RULE_VIOLATION` | 422 | İş kuralı ihlali (ör. risk limiti aşımı, onaylı faturayı düzenleme) |
| `TOO_MANY_REQUESTS` | 429 | Kullanıcı istek sınırını aştı; `Retry-After` başlığı kaç saniye bekleneceğini yazar (S33) |
| `INTERNAL_ERROR` | 500 | Beklenmeyen hata (detay yalnızca logda, istemciye stack trace gönderilmez) |

## 4. Frontend Mimarisi

```
frontend/src
├── main.jsx            Router + AuthProvider
├── App.jsx             Rota tanımları
├── api/client.js       fetch sarmalayıcı; ApiResponse zarfını çözer, ApiError fırlatır
├── hooks/useApi.js     Yükleme/hata durumlu veri çekme
├── context/            AuthContext (S2'de Keycloak)
├── components/         Layout (rol bazlı menü), DataState, ortak tablo/form bileşenleri
└── pages/<modül>/      Sayfalar
```

- **Routing:** React Router 6; modül başına üst rota (`/cari`, `/stok`, `/fatura`…).
- **State:** Oturum ve kullanıcı bilgisi Context API'de; sayfa verisi bileşen içinde (`useApi`). Redux gerekmez.
- **Sayfa paketleri (S22):** Her sayfa `React.lazy` ile ayrı pakettir, açılınca indirilir; beklerken `Suspense` iskelet görünümü gösterir. Paket adları içerik özetli olduğu için nginx bunları bir yıl önbellekte tutar ve sıkıştırır, `index.html` her açılışta denetlenir.
- **Sayfa hatası (S22):** `ErrorBoundary` yalnızca sayfa alanını sarar, menü çalışmaya devam eder. Hata `POST /client-errors` ile loglanır; ekrandaki iz numarası OpenSearch'teki `trace.id` ile aynıdır. Eski sürümün paketi bulunamazsa kullanıcıya sayfayı yenilemesi söylenir.
- **İstek iptali (S22):** `useApi` ve `SearchSelect`, koşul değişince veya sayfadan çıkılınca eski isteği `AbortController` ile keser. Tarayıcı yanıtı beklemez; sunucuda başlamış sorgu ise kendi süresinde biter.
- **Portal (S22):** Ctrl+K araması ve kısa bildirimler `createPortal` ile `body`ye çizilir, kart taşması onları kesemez. Bildirim yalnızca biten işi söyler; hatalar formun yanında kalıcı durur.
- **Tema (S22):** Renkler `styles.css` başındaki değişkenlerden gelir; koyu tema aynı değişkenleri değiştirir. Tercih `localStorage`da durur, `public/theme.js` ilk çizimden önce uygular.
- **API:** Yalnızca `api/client.js` üzerinden. Geliştirmede Vite proxy, container'da nginx `/api` → `backend:8080` yönlendirmesi yapar; tarayıcı tek origin gördüğü için CORS gerekmez.
- **Mobil (S10):** `mobile/` — Expo SDK 58 + React Navigation 7. Aynı REST uç noktaları ve yanıt sözleşmesi; Keycloak `erp-mobile` istemcisiyle PKCE (sistem tarayıcısı, 2FA dahil), refresh token güvenli depoda. Ekranlar: ana sayfa (bekleyen işler), cari + tahsilat, ürün/stok + barkod okutma (kamera), satış faturaları, gelen fatura kabul/ret/yönetici onayı. Rol kuralları web ile aynı. Telefonla denemek için Keycloak'ın genel adresi `KEYCLOAK_PUBLIC_URL` ile ayarlanır (token `iss` değeri hem web hem mobilde aynı olmalı). Ayrıntı: `mobile/README.md`.

## 5. Güvenlik (S2)

```mermaid
sequenceDiagram
    participant U as Kullanıcı
    participant W as React
    participant K as Keycloak
    participant L as OpenLDAP
    participant A as Spring Boot API
    U->>W: Uygulamayı aç
    W->>K: Authorization Code + PKCE yönlendirmesi
    K->>L: Kullanıcı adı/şifre doğrulama
    K->>U: TOTP kodu iste (2FA)
    U->>K: 6 haneli kod
    K-->>W: access token (JWT, roller dahil) + refresh token
    W->>A: GET /api/v1/... Authorization: Bearer JWT
    A->>A: İmza (JWKS), süre, rol kontrolü
    A-->>W: ApiResponse
```

| Konu | Karar |
|---|---|
| Protokol | OpenID Connect, Authorization Code + PKCE (web ve mobil public client) |
| Kullanıcı deposu | OpenLDAP; Keycloak "User Federation" ile bağlanır |
| Roller | Realm rolleri: `MUHASEBE`, `SATIS`, `DEPO`, `YONETICI` → Spring `ROLE_*` |
| 2FA | Keycloak OTP politikası; `YONETICI` ve `MUHASEBE` için zorunlu |
| Backend | `spring-boot-starter-oauth2-resource-server`; stateless, oturum yok |
| Yetki | URL seviyesinde `SecurityFilterChain` + metot seviyesinde `@PreAuthorize` |
| Denetim | Kritik işlemler `audit_log`'a, JWT'deki kullanıcı ile |
| Kullanıcı kaydı | İlk API çağrısında (`GET /api/v1/me`) token'daki kullanıcı `app_user` tablosuna yazılır/güncellenir |
| HTTP güvenlik başlıkları | Web arayüzü (`frontend/nginx.conf`): `X-Frame-Options: SAMEORIGIN`, CSP `frame-ancestors 'self'; object-src 'none'; base-uri 'self'; form-action 'self'`, `nosniff`, `Referrer-Policy`, `Permissions-Policy`, sürüm gizli. API: Spring Security varsayılanları (`DENY`, `nosniff`, `no-store`). CI: `verify-k8s.sh` ve `SecurityHeadersIntegrationTest` |

### 5.1 Uygulama (S2)

| Parça | Dosya | Açıklama |
|---|---|---|
| LDAP verisi | `infra/openldap/ldif/01-erp.ldif` | `ou=people` kullanıcılar, `ou=groups` rol grupları (`groupOfNames`) |
| Realm | `infra/keycloak/import/erp-realm.json` | Roller, istemciler, LDAP federasyonu, 2FA akışı; Keycloak ilk açılışta içe aktarır |
| İstemciler | `erp-web` (public, PKCE), `erp-mobile` (public, PKCE), `erp-ci` (yalnızca geliştirme/CI, şifre ile token) | Üretimde `erp-ci` silinir |
| 2FA kuralı | `MFA_REQUIRED` rolü; `YONETICI` ve `MUHASEBE` bu rolü bileşik olarak içerir | `browser-2fa` akışı: kullanıcı adı/şifre → rol varsa TOTP. Kayıtlı TOTP yoksa ilk girişte kurulum ekranı açılır |
| Rol eşleme | `KeycloakJwtAuthenticationConverter` | `realm_access.roles` → `ROLE_*` |
| Issuer / JWKS | `erp.security.issuer-uri`, `erp.security.jwk-set-uri` | Container'da imza anahtarı `http://keycloak:8080` üzerinden çekilir, `iss` ise `http://localhost:8180/realms/erp` olarak doğrulanır |
| Hata yanıtları | `RestAuthHandlers`, `GlobalExceptionHandler` | 401 `UNAUTHORIZED`, 403 `FORBIDDEN`, standart `ApiResponse` formatında |
| Web | `frontend/src/auth/keycloak.js`, `context/AuthContext.jsx` | `keycloak-js`; token 30 sn kala yenilenir, her istekte `Authorization: Bearer` |
| CI | `infra/ci/verify-identity.sh` | Gerçek Keycloak + OpenLDAP ile her kullanıcının giriş yapıp doğru rolleri aldığını ve 2FA akışının etkin olduğunu doğrular |

## 6. Loglama ve Gözlemlenebilirlik

### 6.1 Loglama (Log4j2)

| Log türü | Nerede | Seviye |
|---|---|---|
| İstek/yanıt özeti: metot, yol, durum, süre | `RequestLoggingFilter` (logger: `http`) | INFO; 5xx → ERROR; > 2 sn → WARN |
| İş akışı: "Fatura onaylandı no=… cari=…" | Service katmanı | INFO |
| İş kuralı reddi | `GlobalExceptionHandler` | INFO |
| Eşzamanlılık / bütünlük ihlali | `GlobalExceptionHandler` | WARN |
| Beklenmeyen hata (stack trace ile) | `GlobalExceptionHandler` | ERROR |
| Geliştirme ayrıntısı | Her yer | DEBUG (yalnızca `dev`) |

- **Format:** Container'da [ECS](https://www.elastic.co/guide/en/ecs/current/index.html) (Elastic Common Schema) JSON — `@timestamp`, `log.level`, `message`, `service.name`, `trace.id`, `span.id`, `labels.requestId`. OpenSearch bu alanları `erp-logs` şablonuyla indeksler.
- **Gizlilik:** İstek/yanıt gövdeleri loglanmaz (VKN/TCKN, IBAN, tutar içerebilir). Gerekirse alan maskelemeyle seçili iş logları yazılır.

### 6.2 Aktarım ve izleme (S8)

```mermaid
flowchart LR
    subgraph Backend
        L[Log4j2<br/>ECS JSON] 
        T[Micrometer Tracing<br/>OTel köprüsü]
        M[Micrometer<br/>OTLP metrik]
    end
    L -- Kafka appender --> K[(Kafka<br/>erp-logs)]
    K --> DP[Data Prepper]
    T -- OTLP/HTTP --> C[OTel Collector]
    M -- OTLP/HTTP --> C
    C -- OTLP/gRPC --> DP
    DP --> OS[(OpenSearch)]
    OS --> D[OpenSearch Dashboards]
```

| Sinyal | Kaynak | Taşıma | OpenSearch indeksi | Dashboards'ta |
|---|---|---|---|---|
| Log | Log4j2, ECS JSON (`trace.id`, `span.id`, `labels.requestId`) | Kafka `erp-logs` → Data Prepper | `erp-logs-YYYY.MM.dd` | Discover → `erp-logs-*` |
| Trace | Micrometer Tracing (W3C `traceparent`); HTTP, servis ve **SQL sorgusu** span'leri | OTLP → OTel Collector → Data Prepper | `otel-v1-apm-span-*`, servis haritası | Observability → Trace analytics |
| Metrik | Micrometer: HTTP süreleri, JVM, bağlantı havuzu + **iş metrikleri** | OTLP → OTel Collector → Data Prepper | `erp-metrics-YYYY.MM.dd` | Discover → `erp-metrics-*` |

**Neden OTel Java agent'ı değil Micrometer?** Spring Boot 3'ün yerleşik gözlem altyapısı ek bir agent indirmeden çalışır, normal testlerde de etkin olabilir ve `traceId`'yi MDC'ye kendisi koyar; böylece her log satırı trace ile eşleşir. SQL span'leri `datasource-micrometer` ile eklenir. Yapılandırma `application.yml` → `management.tracing`, `management.otlp`; ihracat yalnızca uç nokta verildiğinde açılır.

**İz numarası:** Her yanıt `X-Request-Id` ve `X-Trace-Id` başlıklarını, gövde de `traceId` alanını taşır. Web arayüzü hata mesajında "İz no" gösterir; destek ekibi bu numarayla Dashboards'ta ilgili log satırlarını ve trace'i bulur. Denetim kayıtlarının `trace_id` alanı da aynı trace id'dir.

**İş metrikleri** (`BusinessMetrics`):

| Metrik | Etiketler | Anlamı |
|---|---|---|
| `erp.invoice.approved`, `erp.invoice.amount` | `document_kind`, `invoice_type` | Onaylanan satış faturası sayısı ve tutar dağılımı (TL) |
| `erp.invoice.sent` | `result` | Entegratöre gönderim başarı/hata |
| `erp.payment.created`, `erp.payment.amount` | `direction`, `method` | Tahsilat/ödeme sayısı ve tutarı (TL) |
| `erp.inbox.received`, `erp.inbox.decided` | `source`, `result` | Gelen kutusu akışı |
| `erp.stock.insufficient` | — | Yetersiz stok nedeniyle reddedilen çıkışlar |

**Çalıştırma:**

```bash
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d --build
```

Dashboards: http://localhost:5601. İndeks desenleri (`erp-logs-*`, `erp-metrics-*`, `otel-v1-apm-span-*`) `opensearch-init` servisiyle otomatik oluşur.

**Hazır pano:** Dashboards menüsünde *SAÜ ERP — İşletim panosu* (`infra/observability/opensearch/dashboards.ndjson`): HTTP durum koduna göre istekler, seviyeye göre log satırları, en yavaş uç noktalar (p95), en çok süre alan SQL sorguları, uyarı ve hatalar. Hata satırındaki `trace.id`, arayüzdeki "İz no"dur. CI, panonun kullandığı alanların indekslerde bulunduğunu denetler.

**Doğrulama:** CI'daki *Gözlemlenebilirlik* işi tüm sistemi bu katmanla ayağa kaldırır, bilinen bir trace id ile API çağrısı yapar ve aynı trace id'nin hem log (Kafka yolu) hem span (OTel yolu) olarak OpenSearch'e ulaştığını, metriklerin yazıldığını doğrular (`infra/ci/verify-observability.sh`).

## 7. İş Akışı (jBPM, S14)

İlk süreç **gelen fatura onayıdır** (AKS-01). Akış koda değil şemaya yazılıdır: `backend/src/main/resources/bpmn/gelen-fatura-onayi.bpmn`. Süreci **jBPM 10.2** (Apache KIE) yürütür. Ayrı sunucu veya container gerekmez; motor backend uygulamasının içinde çalışır.

![Gelen fatura onayı](img/gelen-fatura-onayi.png)

| Parça | Görevi |
|---|---|
| `gelen-fatura-onayi.bpmn` | Adımlar, limit ayrımı, hatırlatma. BPMN 2.0'dır, bpmn.io gibi araçlarda açılır |
| `kogito-maven-plugin` | Derlemede şemayı Java koduna çevirir; hatalı şema derlemeyi durdurur |
| `ApprovalWorkflow` | Servislerin bildiği arayüz. jBPM sınıfları bu arayüzün arkasında kalır |
| `JbpmApprovalWorkflow` | Yetkiyi denetler, bekleyen adımı tamamlar. Sıradaki adımı şema seçer |
| `ProcessStepRecorder` | Her adımın kişisini ve zamanını `process_step` tablosuna yazar (AKS-03) |
| `InboxDeadlineReminder` | Şemadaki "Hatırlatma" adımı; e-postayı kuyruğa koyar |
| `JbpmConfig` | jBPM'i Spring'e tanıtır |

**Bir kabul nasıl ilerler?** `POST /inbox/{id}/accept` → `InboxDecisionService.accept` kontrolleri yeniden çalıştırır → `JbpmApprovalWorkflow.onAccept` BR-13 yetkisini denetler, `inceleme` görevini `karar=KABUL` ve `onayGerekli` ile tamamlar → şemadaki ayrım belgeyi yönetici onayına veya aktarıma götürür → belgenin durumu, sürecin durduğu adımdan belirlenir.

**Yeniden başlatma:** süreç durumu bellekte değil `process_instances` tablosundadır. Uygulama kapanıp açılınca süreç kaldığı adımdan sürer (`InboxProcessIntegrationTest`).

**Hata olursa:** süreç kaydı, belge, denetim kaydı ve e-posta kuyruğu aynı transaction'dadır. Biri yazılamazsa hepsi birlikte geri alınır; belge ile süreç ayrı düşmez. Ticari faturanın yanıtı da bu işlemde kuyruğa yazılır, entegratöre işlem kesinleşince gider (S32).

**Hatırlatma:** `InboxScheduler` her sabah 08:10'da yanıt süresine `inbox.dueSoonDays` (varsayılan 2) gün veya daha az kalan belgelerin sürecine `sureYaklasti` sinyali gönderir. E-posta, belge hangi adımda bekliyorsa o role gider; aynı adım için bir kez gönderilir. Saat jBPM zamanlayıcısında değil günlük görevdedir, çünkü motorun varsayılan zamanlayıcısı bellektedir ve uygulama kapanınca kaybolur.

**Güvenlik:** jBPM her süreç için REST uçları da üretir. Bunlar `JbpmConfig`'te kapalıdır; açık kalsalardı süreç, rol ve limit denetimi atlanarak ilerletilebilirdi.

**jBPM kararı:** S6'da akış, uygulama içi durum makinesiyle yazılmıştı; o sırada jBPM 7'nin Spring Boot 3 ile çalışmadığı ve yerini alanın ayrı ortam istediği varsayılmıştı. jBPM 10 Spring Boot 3 üzerinde ve uygulamanın içinde çalıştığı için akış jBPM'e taşındı. Bedeli: uygulama paketi yaklaşık 100 MB'tan 134 MB'a çıktı ve veritabanına motorun dört tablosu eklendi.

**Eski belgeler:** jBPM'den önce alınmış açık belge, üzerinde ilk işlem yapıldığında (veya hatırlatma gününde) bulunduğu adımdan sürece alınır; geçmiş kişi ve zaman belgedeki kayıttan taşınır.

**Zamanlanmış görev:** `InboxScheduler` her gece 02:15'te (Europe/Istanbul) 8 günlük yanıt süresi dolmuş ticari faturaları — gelen ve giden — kabul edilmiş sayar (BR-11). Aynı işlem `POST /api/v1/inbox/auto-accept-expired` ile elle de çalıştırılabilir.

**Güvenlik:** Gelen UBL XML dış kaynaklıdır; ayrıştırıcıda DTD ve dış varlıklar kapalıdır (XXE). Yüklenen dosyalar rastgele adla `erp.storage.dir` altında saklanır, tür ve boyut sınırlıdır, SHA-256 tutulur.

### 7.1 E-postayla gelen faturalar (EPS-04, S15)

Kod `com.sau.erp.inbox.mail` paketindedir. `MailInboxScheduler` 5 dakikada bir `MailInboxReader`'ı çalıştırır; o da kutuyu `ImapMailbox` ile okuyup her e-postayı `MailIntakeService`'e verir.

| Ek | Sonuç |
|---|---|
| XML, gönderen tanınıyor | Alanlar okunur, belge gelen kutusunda açılır, onay süreci başlar |
| PDF, aynı e-postada XML var | O belgenin görüntüsü olur |
| PDF tek başına | "Bilgi bekliyor": muhasebe alanları girer, dosya hazırdır |
| Gönderen tanınmıyor | Karantina: muhasebe "Göndereni tanıyorum" derse işlenir |
| Tür, boyut (10 MB) veya içerik uygun değil | Alınmaz, nedeni listede görünür |

**Aynı e-posta iki kez işlenmez:** `inbox_mail.message_key` tekildir ve e-postanın işlenmesi bu kaydı açmakla başlar. İki uygulama kopyası aynı anda okusa bile ikincisi boş döner. **Aynı fatura iki kez açılmaz:** dosyanın SHA-256 değeri, ETTN ve gönderen + fatura no denetlenir.

**Gönderen nasıl tanınır?** Adres, aktif bir tedarikçi kartındaki e-posta ile aynı olmalı ve XML'deki VKN/TCKN o tedarikçiye ait olmalıdır. Gönderen adresi taklit edilebildiği için posta sunucusunun DMARC sonucu "fail" ise ek karantinaya düşer. Posta sunucusu bu sonucu yazmıyorsa taklit yakalanamaz; bu yüzden hiçbir fatura kendiliğinden kabul edilmez, hepsi kontrol ve onaydan geçer.

**Hata olursa:** her e-posta kendi transaction'ındadır, birinin hatası diğerlerini durdurmaz; hatalı olan 7 gün boyunca her okumada yeniden denenir. Bağlantı veya şifre hatası ekranda ve Bugün Masası'nda görünür. Kutu salt okunur açıldığı için neyin işlendiğini posta kutusu değil veritabanı bilir. Uygulama uzun süre kapalı kalırsa son başarılı okumadan devam edilir.

**e-Faturanın aslı sonra gelirse:** entegratörden aynı ETTN ulaştığında ikinci belge açılmaz; açık olan belge resmî e-Faturaya dönüşür ve yanıt süresi o gün başlar. Tutarı farklıysa ve belge yönetici onayındaysa dönüştürülmez, `409` döner.

## 8. Dağıtım (Docker Compose)

| Servis | İmaj | Port | Not |
|---|---|---|---|
| `postgres` | postgres:16-alpine | 5432 | Kalıcı volume `pgdata`, healthcheck |
| `backend` | `./backend` (çok aşamalı: Maven → JRE 21) | 8080 | Root olmayan kullanıcı; postgres sağlıklı olunca başlar |
| `frontend` | `./frontend` (Node build → nginx) | 3000 | `/api` → backend proxy |
| `keycloak`, `openldap` | — | 8180, 389 | S2 |
| `kafka`, `opensearch`, `opensearch-dashboards`, `data-prepper`, `otel-collector`, `opensearch-init` | resmi imajlar | 29092, 9200, 5601, 4317/4318 | `docker-compose.observability.yml` ile eklenir |

Çalıştırma:

```bash
docker compose up -d --build
```

Gözlemlenebilirlik katmanıyla (loglar ve trace'ler OpenSearch'e; ~3 GB ek bellek):

```bash
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d --build
```

## 9. Test Stratejisi

| Tür | Araç | Kapsam | Örnek |
|---|---|---|---|
| Unit | JUnit 5, Mockito, AssertJ | Service iş kuralları (DB yok) | `DefinitionServiceTest` |
| Web katmanı | `@WebMvcTest`, MockMvc | Yanıt formatı, hata eşlemesi, doğrulama | `DefinitionControllerTest` |
| Entegrasyon | `@SpringBootTest`, Testcontainers (PostgreSQL 16) | Flyway migration + Hibernate doğrulama + uçtan uca API. Tüm sınıflar tek container ve tek Spring context'i paylaşır (`IntegrationTestBase`) | `PartyIntegrationTest` |
| Frontend | Vitest | API istemcisi, yardımcı fonksiyonlar | `client.test.js` |
| Uçtan uca | Playwright | Ekran turu; sayfa hatası, Ctrl+K, istek iptali ve tema denetimi | `e2e/gezinme.spec.mjs` |
| Performans (S11) | k6 veya JMeter | Liste/detay < 2 sn hedefi | — |

Kural: her yeni iş kuralı (BR-xx) en az bir unit testle, her yeni modül en az bir entegrasyon testiyle gelir. Kuralların kod ve test karşılıkları [izlenebilirlik tablosundadır](07-is-kurali-izlenebilirligi.md); `BusinessRuleDocsTest` tabloyu her derlemede denetler.

## 10. CI/CD

```mermaid
flowchart LR
    PR[Pull request / main'e push] --> B[Backend<br/>mvn verify<br/>unit + entegrasyon]
    PR --> F[Frontend<br/>npm test + build]
    B --> D[Docker<br/>compose config + build]
    F --> D
    D -. "CD (planlanan)" .-> R[GHCR'a imaj push<br/>sunucuda compose pull + up]
```

- **CI (aktif):** `.github/workflows/ci.yml`. `main` dalı yalnızca PR ile ve CI yeşilken güncellenir.
- **CD (tasarım):** `main`'e birleşince imajlar `ghcr.io/<kullanıcı>/erp-backend:<commit>` olarak yayımlanır; hedef sunucuda `docker compose pull && docker compose up -d`. Migration'lar uygulama açılışında Flyway ile otomatik çalışır.
- **Dal stratejisi:** `main` + kısa ömürlü özellik dalları (`sprint-N/konu`).

## 11. Geliştirme Ortamı

| Araç | Sürüm |
|---|---|
| JDK | 21 (Temurin) |
| Maven | 3.9+ |
| Node.js | 22 LTS |
| Docker Desktop | güncel |
| IDE | IntelliJ IDEA / VS Code |

Yerel çalışma (yalnızca veritabanı container'da):

```bash
docker compose up -d postgres
cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=dev
cd frontend && npm install && npm run dev
```

## TCMB günlük döviz kuru (S31)

`ExchangeRateScheduler`, iş günleri 16.00'da `ExchangeRateService.refresh` çağırır; o günün kuru gelmediyse 17.00 ve 18.00'de yeniden dener. Uygulama açıldıktan 15 saniye sonra da bir kez çalışır ve son 10 günün eksiklerini tamamlar. Kuru olan gün yeniden sorulmaz.

- **Kaynak:** `ExchangeRateSource` arayüzü, bugün `TcmbRateSource` (`/kurlar/yyyyMM/ddMMyyyy.xml`). Kur açıklanmayan günün dosyası yoktur, TCMB 404 döner. JPY gibi 100'lük açıklanan birim 1'e bölünür.
- **Süre sınırı:** bağlantı 5, yanıt 10 saniye (`erp.exchange-rate.*`). Ulaşılamazsa log'a uyarı yazılır, kalan günler o turda denenmez, uygulama çalışmaya devam eder. Ağ beklenirken veritabanı işlemi açık tutulmaz.
- **Öneri:** belge tarihinden **önce** açıklanan son **döviz alış** kuru. TCMB kuru 15.30'da açıklar ve ertesi gün Resmî Gazete'de yayımlanır; İstanbul Vergi Dairesi Başkanlığının 18.08.2017 tarihli özelgesi faturada o gün yayımlanmış kuru esas alır. Hafta sonu ve tatilde son geçerli kur gelir. 10 günden eski kur önerilmez.
- **Son söz kullanıcının:** kur sunucuda hâlâ zorunlu alandır (BR-08) ve öneri kendiliğinden kaydedilmez. `RateField` yalnızca boş kutuyu veya kendi doldurduğu kutuyu günceller; elle yazılan ve kayıttan gelen kura dokunmaz.

## Tahsilat koruması (S28)

**Sorun:** Kaydet düğmesine çift tıklamak iki tahsilat fişi yazıyordu. Aynı fişe aynı anda gelen iki kapama isteği de fişin tutarından fazlasını kapatabiliyordu; 5 TL'lik fiş 10 TL fatura kapattı.

**Çift kayıt:** Web ve mobil form açılınca bir UUID üretir ve `Idempotency-Key` başlığında gönderir. `IdempotencyService` anahtarı fişle aynı transaction'da `idempotency_key` tablosuna yazar.

| Durum | Sonuç |
|---|---|
| Aynı anahtar, aynı istek | Yeni fiş yok, ilk fiş döner |
| Aynı anahtar, aynı anda iki istek | İkincisi tekil anahtarda bekler, sonra ilk fişi döner |
| Aynı anahtar, farklı bilgi veya kullanıcı | `409 CONFLICT` |
| İlk istek hata aldı | Anahtar geri alınır, aynı anahtarla yeniden denenebilir |

Anahtar her tıklamada değil form başına üretilir. Bağlantı koptuğunda ilk istek sunucuya ulaşmış olabilir; yeni anahtar ikinci bir fiş açardı.

**Kapama:** `PaymentAllocationService` önce fişi, sonra faturaları id sırasıyla kilitler ve kalan tutarları kilitlerden sonra okur. Sıra her yerde aynı olduğu için iki işlem birbirini kilitleyemez. Kapama kaldırma ve fiş iptali de aynı fiş kilidini alır.

**Yeni bir uca eklemek:** Servis metodunda `idempotency.execute(anahtar, işlem, istek, kaydet, kimlik, oku)` çağrılır. Anahtarı kabul eden uçlar (S34 ile dört oldu):

| Uç | Saklanan kimlik | Not |
|---|---|---|
| Tahsilat / ödeme | Fiş | |
| Virman | Çıkış hareketi | Virman iki hareket yazar; yanıttaki `transferGroup` bu hareketten okunur |
| Elle cari hareket | Cari hareket | Cari numarası adrestedir, istek özetine ayrıca katılır. Katılmasaydı aynı anahtar başka caride ilk carinin kaydını döndürürdü |
| Elle stok hareketi | Stok hareketi | |

Kasa masraf/gelir hareketi ve merkez depoları arası transfer henüz korunmuyor.

**Açık kalan formlar:** Son üç form kayıttan sonra ekranda kalır. `useIdempotentSubmit` anahtarı hata ve kopmada korur, başarılı kayıtta yeniler; yenilemeseydi art arda girilen ikinci gerçek kayıt `409` alırdı. İstek sürerken düğmeyi de kapatır. Cari hareket formu cari değişince sıfırlanır.

**Karşılıksız çek:** `ChequeService.bounce` önce çekin tahsilat fişini kilitler, sonra bütün kapamaları ve kur farklarını kaldırır. Fatura yeniden açılır, müşteri çekin tahsilattaki kurla TL karşılığı kadar borçlanır.

## Kaydedilmemiş fatura uyarısı (S27)

Fatura formunda değişiklik varken menüye tıklanırsa, geri tuşuna basılırsa veya sekme kapatılırsa program önce sorar. Değişiklik geri alındıysa veya fatura kaydedildiyse sormaz.

- **`useReducer`:** formun başlığı ve kalemleri birlikte değişir. Bütün değişiklikler `utils/invoiceForm.js` içindeki tek fonksiyondan geçer. Bu fonksiyon React'e bağlı olmadığı için tarayıcı açmadan test edilir.
- **Değişiklik nasıl anlaşılır?** Formun açıldığı andaki hali saklanır ve şimdiki halle karşılaştırılır. "Bir tuşa basıldı" işareti kullanılmaz; eski değere dönülünce uyarı da kalkar.
- **`useBlocker`:** React Router'ın sayfadan çıkışı durduran hook'u. Yalnızca veri yönlendiricisiyle çalıştığı için `BrowserRouter` yerine `createBrowserRouter` kullanılır; sayfa adresleri aynıdır.
- **Sınır:** sekme kapanırken çıkan uyarının metnini tarayıcı belirler.

Testler: `invoiceForm.test.js`, `e2e/gezinme.spec.mjs`.

## Alış fiyatının gizlenmesi (S26)

Yalnızca SATIS rolü olan kullanıcıya ürün kartında alış fiyatı gönderilmez (MAL-03). Alan ekranda gizlenmekle kalmaz, sunucu yanıta hiç yazmaz; tarayıcının ağ sekmesinden de görülemez. DEPO rolü kartı düzenlediği için fiyatı görmeyi sürdürür, aksi halde kaydederken fiyat silinirdi.

Test: `StockIntegrationTest`.

## Kur farkı (S25)

**Sorun:** 100 USD'lik fatura 30 kurdan kesilip 35 kurdan tahsil edilirse döviz borcu kapanır, ama TL cari 500 TL açık kalır. BR-27 bu farkın hesaplanıp ayrı satırda gösterilmesini ister.

**Akış:** fatura kapanırken `ExchangeDifferenceService` farkı hesaplar, cariye ayrı bir `EXCHANGE_DIFFERENCE` hareketi yazar ve `exchange_difference` tablosunda iki kuru saklar. Muhasebenin Bugün Masası'na "Kur farkı için karar bekliyor" işi düşer.

| Karar | Sonuç |
|---|---|
| Fatura gerekmiyor | Hareket kalır, gerekçe zorunludur |
| Fatura gerekiyor | Hareket ters kayıtla geri alınır. Aynı farkı kur farkı faturası yazacağı için iki kez sayılmaz. Faturayı muhasebe ayrıca girer |

**Yön:** tahsilatta kur yükselirse, ödemede kur düşerse fark lehimizedir ve cariye borç yazılır. Tersinde alacak yazılır.

**Yuvarlama:** fark birikimli tutardan hesaplanır. Fatura kaç parçada kapanırsa kapansın farkların toplamı kuruşu kuruşuna aynıdır.

**Geri alma:** kapama kaldırılınca veya fiş iptal edilince fark da ters kayıtla geri alınır. Daha önce ters çevrilmiş hareket ikinci kez çevrilmez.

**Sınır:** V15'ten önce yapılmış dövizli kapamalar için geriye dönük fark yazılmaz. Program verginin nasıl uygulanacağına karar vermez.

Testler: `ExchangeDifferenceTest`, `ExchangeDifferenceIntegrationTest`.

## "Neden bu rakam?" izi (S24)

Cari bakiye, stok miktarı, ortalama maliyet ve kâr rakamının yanındaki **Neden?** bağlantısı, rakamı oluşturan hareketleri açar (IZ-01). Her satırda belge, onaylayan, kaydeden ve zaman görünür (IZ-02).

**Rakam nasıl doğrulanır?** `TraceService` hareketleri tek tek toplar, sonra ekranın kendi servisinden gelen rakamla karşılaştırır. Fark varsa ekran bunu gizlemez, uyarı gösterir. Ortalama maliyet ise hareketler baştan oynatılarak yeniden hesaplanır (`CostLedger`).

**Kuruş farkı:** kâr raporu artık satış ve maliyeti satır satır kuruşa yuvarlayıp toplar. Eskiden önce toplayıp sonra yuvarlıyordu; o zaman satırların toplamı rapordan bir iki kuruş sapabilirdi.

**Çok hareket varsa:** en yeni 500 hareket listelenir, eskiler veritabanında toplanıp tek satırda gösterilir. Liste sanallaştırılmıştır.

**Yetki:** iz, rakamın göründüğü ekranla aynı rollere açıktır. Kullanıcının açamayacağı belgenin numarası ve onaylayanı sunucudan hiç gönderilmez. Şube çalışanı yalnızca kendi deposunun hareketlerini görür.

**Fikrin kaynağı:** ERPNext'in *General Ledger* ve *Stock Ledger Invariant Check* raporları incelendi (yürüyen bakiye, belge bağlantısı, "kayıtlı ve beklenen" karşılaştırması). Kod alınmadı. Bizim eklediklerimiz: rakamın yanından tek tıkla erişim, onaylayan bilgisi, belge yetkisi ve kâr izi.

Testler: `TraceIntegrationTest`.

## Entegratöre gönderim ve durum izleme (S23)

Uygulama entegratörü yalnızca `IntegratorClient` arayüzüyle tanır (adaptör yapısı). Gerçek bir entegratöre geçmek için bu arayüzün yeni bir uygulaması yazılır; fatura kodu değişmez. Projede `MockIntegratorClient` çalışır.

**Gönderim neden üç adım?** Entegratör ayrı bir sistemdir; veritabanındaki işlemi geri almak, ona ulaşmış faturayı geri almaz. Bu yüzden `InvoiceDeliveryService`:

1. "Gönderiyorum" kaydını (`einvoice_submission`, `PENDING`) yazar ve kalıcı yapar.
2. Entegratörü veritabanı işleminin dışında çağırır. Yavaş yanıt, veritabanı bağlantısını ve kilidini tutmaz.
3. Sonucu yazar: başarılıysa fatura `SENT`, geri çevrildiyse `ERROR`.

**Yanıt gelmezse (ENT-02):** belgenin ulaşıp ulaşmadığı bilinmez, kayıt `PENDING` kalır. Körlemesine yeniden göndermek alıcıya iki fatura gitmesine yol açabilir. Bu yüzden önce ETTN ile sorulur:

| Entegratörün cevabı | Yapılan |
|---|---|
| Belge bende | Gönderim başarılı yazılır, yeniden gönderilmez |
| Belge bende yok | Deneme `YANIT_YOK` ile kapanır, belge yeniden gönderilir. Üst üste 3 kayıpta fatura `ERROR` olur |
| Yine yanıt yok | Hiçbir şey değişmez, sonraki turda yeniden sorulur |

Sonuç belirsizken yeniden gönderim ve iptal kapalıdır. Program 2. adımda kapansa da kayıt durduğu için açılınca aynı yoldan tamamlanır.

**Durumun kendiliğinden ilerlemesi (ENT-01):** `InvoiceDeliveryScheduler` 30 saniyede bir yoldaki faturaları sorgular; ulaşanlar `DELIVERED` olur. Açık fatura sayfası 10 saniyede bir bakar ve değişince yenilenir. 15 dakikadır yanıtı gelmeyen ve `invoice.deliveryWarnHours` (varsayılan 24) saattir ulaşmayan fatura Bugün Masası'na düşer.

**Aynı anda iki işlem:** fatura satırı `SELECT ... FOR UPDATE` ile kilitlenir. Ayrıca kısmi benzersiz indeks (`ux_submission_pending`), bir faturanın sonucu belirsiz ikinci gönderimini veritabanında da engeller.

**Simülatörün senaryoları** (`erp.integrator.mock`, alıcının VKN'sine göre; belgeler `mock_integrator_document` tablosunda):

| Alıcı (örnek veri) | Ne olur? |
|---|---|
| VKN 1357924685 | Gönderim geri çevrilir |
| M-005 Hendek Gıda | Alıcıya 5 dakika sonra ulaşır |
| M-003 Sapanca Otelcilik | Belge ulaşır ama yanıtı kaybolur; yaklaşık 1,5 dakika içinde kendiliğinden düzelir |
| T-003 Sakarya Bilişim | İlk gönderim yolda kaybolur; sorgulanınca yeniden gönderilir |
| Diğerleri | Hemen ulaşır |

Testler: `InvoiceDeliveryIntegrationTest`.

## Gerçek entegratöre hazırlık (S32)

**Kabul/ret yanıtı (ENT-03).** Önceden yanıt, karar kaydı kesinleşmeden gönderiliyordu. Sonradan veritabanı hatası olursa karar dışarıda var, bizde yok olurdu. Artık transactional outbox kullanılır:

1. `InboxDecisionService` belge satırını `FOR UPDATE` ile kilitler; kararı ve `inbox_response` satırını aynı işlemde yazar.
2. `InboxResponseService` işlem kesinleşince yanıtı veritabanı işleminin dışında gönderir.
3. Sonuç yazılır. Entegratöre ulaşılamazsa `InboxResponseScheduler` 1, 5, 15, 30 dakika ve sonra saatte bir yeniden dener.

Satır kilidi iki işi görür. Aynı anda gelen kabul ve retten ikincisi "zaten karar verilmiş" hatası alır. Ayrıca jBPM'in bellekteki süreç kilidi ile veritabanı kilidinin ters sırada alınıp iki isteğin birbirini sonsuza dek beklemesi önlenir.

| Durum | Yapılan |
|---|---|
| Yanıt yolda kaybolur | Aynı yanıt yeniden gönderilir. Entegratör aynı ETTN'ye aynı kararı ikinci kez iletmemelidir (`IntegratorClient` sözleşmesi) |
| Uygulama gönderirken kapanır | Kayıt, bir çağrının en uzun süresi ve 1 dakika sonra yeniden alınır |
| İki uygulama kopyası çalışır | `FOR UPDATE SKIP LOCKED` ve ileri alınan `next_attempt_at` sayesinde yanıtı biri gönderir |
| Yanıt 15 dakikadır gitmiyor veya geri çevrildi | Bugün Masası'na yasal son günüyle düşer; iletilmeyen ret süre dolunca kabul sayılır (BR-11) |

**Mükellef sorgusu (ENT-04).** `EInvoiceRegistryClient` boş sonucu yalnızca "servis yanıt verdi, mükellef değil" anlamında döner; ulaşılamazsa istisna fırlatır. `InvoiceApprovalService` sorguyu onay işleminden önce yapar. Yanıt gelmezse fatura taslak kalır, numara almaz ve e-Arşiv'e dönmez. Sorgu ile onay arasında alıcı veya vergi numarası değişirse onay durur.

**Fatura servisleri (S35).** Eski `InvoiceLifecycleService` üçe ayrıldı; davranış aynıdır.

| Sınıf | İşi |
|---|---|
| `InvoiceApprovalService` | Mükellef sorgusu, onay denetimleri, numara, stok ve cari kaydı |
| `InvoiceCancellationService` | İptal, e-Arşiv iptal süresi, ters kayıt (alıcı reddi de bunu kullanır) |
| `InvoiceLifecycleService` | Alıcı yanıtı, süresi dolan yanıt, itiraz, UBL belgesi |

`InvoiceApprovalService`'te `@Transactional` yoktur: sınıfa yazılsaydı mükellef sorgusu da işlemin içine girerdi, özel metoda yazılsaydı aynı sınıfın içinden çağrıldığı için çalışmazdı. Onay işlemini `TransactionTemplate` başlatır.

**Hata ayrımı**

| Hata | Örnek | Davranış |
|---|---|---|
| Geçici: `IntegratorUnavailableException` | Ağ kesintisi, süre aşımı, HTTP 5xx | Yeniden denenir; fatura önce sorgulanır |
| Kalıcı: `IntegratorPermanentException` | Yanlış şifre, HTTP 401/403 | Denenmez. Fatura `ERROR`, yanıt `FAILED` olur ve nedeni ekranda yazar |

**Sahte veya gerçek bağlantı.** Tek ayar vardır: `erp.integrator.provider` (varsayılan `mock`). Gönderim ve mükellef sorgusu birlikte değişir; ayrı olsalardı gerçek fatura sahte listeye göre kesilebilirdi. `IntegratorSetup` açılışta ayarları denetler: bilgi eksikse veya sağlayıcının kodu yoksa uygulama nedenini yazarak açılmaz.

Gerçek entegratör için `IntegratorClient` ve `EInvoiceRegistryClient` uygulamaları yazılır; adres, kimlik ve süre sınırları `IntegratorProperties`'ten alınır. Devre kesici (Resilience4j) bilerek eklenmedi: koruyacağı gerçek HTTP çağrısı henüz yok.

Testler: `InboxResponseIntegrationTest`, `TaxpayerStatusIntegrationTest`, `IntegratorSetupTest`, `InvoiceDeliveryIntegrationTest`.

## Tanımlar ve eski belgeler (S36)

Faturanın PDF'i ve UBL-TR XML'i saklanmaz, her istendiğinde yeniden üretilir. Bu yüzden belgede görünen her tanımın, belge kesildikten sonra değişmemesi gerekir.

| Tanım | Belgede görünen | Nasıl korunur |
|---|---|---|
| Şirket bilgisi | Unvan, VKN, vergi dairesi, adres, telefon, e-posta | Değişiklik yeni sürümdür. `CompanyService.ofInvoice` ve `ofTransfer` belgenin kendi sürümünü verir |
| Birim | Kod (PDF), UBL kodu (XML) | Kullanılmışsa ikisi de kilitlidir. Ad belgede görünmez, değişebilir |
| KDV oranı | Yüzde | Fatura satırında kopyası durur. Kullanılmış oranın yüzdesi de kilitlidir, çünkü ürün kartları tanıma bağlıdır |

**Ne zaman bağlanır:** `InvoiceApprovalService` onayda, `TransferService.ship` sevkte `companies.current()` sürümünü belgeye yazar. Taslak fatura, onaylandığı andaki bilgiyi alır. Cari ekstre ve e-posta metni belge değildir; güncel unvanla üretilir.

**Aynı anda iki değişiklik:** Şirket isteği, formun açıldığı sürümün `id`'sini taşır. Geçerli sürüm artık o değilse `409 CONCURRENT_UPDATE` döner. İki istek denetimi birlikte geçerse tekil `replaces_id` ikincisini durdurur. Birim ve oranda aynı iş `version` ile yapılır. `FOR UPDATE` kilidi, "kullanılmış mı" denetimi ile kayıt arasında tanıma yeni ürün bağlanmasını önler.

**Pasif tanım:** Yeni üründe ve serbest fatura satırında seçilemez. Pasif birimi zaten kullanan ürün o birimle kalır, çünkü stoğu o birimle tutulur. Pasif orandan yeni satır girilemez, ama o oranla kesilmiş faturanın iadesi eski oranla yapılır. UBL kodu `C62` olan son birim silinemez; gelen faturada birimi tanınmayan satır ona yazılır.

**Bilinen sınır:** Müşterinin unvanı ve adresi sürümlü değildir. Müşteri kartı değişirse eski faturanın yeniden üretilen çıktısı da değişir.

Testler: `DefinitionAdminIntegrationTest`, `DefinitionMigrationTest`, `TransferIntegrationTest`, `definitions.test.js`.

## Küçük sorunlar (S37)

**Kasadan eşzamanlı çıkış.** Kasa bakiyesi hareketlerin toplamıdır. İki çıkış aynı anda bakiyeyi okursa ikisi de yeterli görür ve kasa eksiye düşer. `TreasuryService.post`, kasa çıkışında bakiyeyi okumadan önce `treasury_account` satırını kilitler. İkinci çıkış bekler, kalan bakiyeyi görür ve `422` alır. Masraf, virman, ödeme, tahsilat iptali ve çek işlemleri bu metottan geçer. Girişler ve banka hesapları kilitlenmez; banka eksiye düşebilir.

**İadenin açık tutardan düşülmesi.** Satış iadesi ayrı bir faturadır ve `original_invoice_id` ile asıl faturaya bağlanır. Yaşlandırma (RAP-03), cari karttaki vadesi geçmiş tutar (CAR-06), Bugün Masası ve radar (KR-06) bunu `ReturnedAmountSql` parçasıyla düşer.

| Durum | Sonuç |
|---|---|
| Taslak veya iptal edilmiş iade | Düşülmez |
| Yaşlandırma tarihinden sonraki iade | O tarihli raporda düşülmez |
| Parası müşteriye geri ödenmiş iade | Ödenen kısım düşülmez; cariden ödeme fişiyle zaten çıkmıştır |
| Tahsil edilmiş faturanın iadesi | Açık tutar eksiye inmez; alacak cari bakiyede görünür |

**Gelen iade faturası.** İade faturasını malı geri gönderen alıcı keser. Bize gelen `IADE` bu yüzden sattığımız malın dönüşüdür: cariye alacak yazılır, mal depoya girer.

**Bağlantı kesilmesi.** Tarayıcı ağ hatasını kendi dilinde bir `TypeError` ile bildirir ("Failed to fetch", "Load failed"). `api/client.js` bunu `NETWORK_ERROR` kodlu Türkçe `ApiError`'a çevirir. İptal edilen istek (`AbortError`) hata sayılmaz.

Testler: `TreasuryConcurrencyIntegrationTest`, `ReturnDeductionIntegrationTest`, `InboxIntegrationTest`, `client.test.js`.

## İşletim paketi (S33)

**Zamanlanmış görevler (ShedLock).** Kubernetes'te 2–5 kopya çalışır ve her kopyada aynı zamanlayıcılar vardır. ShedLock, görevi başlatan kopyaya `shedlock` tablosunda kilit verir; diğerleri o turu atlar.

- Bu bir üst katmandır. Çift kaydı yine işin kendi korumaları önler: `SKIP LOCKED`, `pg_advisory_xact_lock`, `@Version`, tekil anahtar. ShedLock yalnızca boşa yapılan çift işi kaldırır.
- `lockAtLeastFor`: iş kısa sürse de kilit bu kadar tutulur. Kopyaların zamanlayıcıları birkaç saniye arayla uyandığı için gerekir. Aralıklı görevde aralıktan biraz kısadır (15 saniyelik e-posta görevinde 10 saniye), saatli görevde 5 dakikadır.
- `lockAtMostFor`: kopya işi bitiremeden çökerse kilit bu süre sonunda açılır.
- `radar-after-documents` görevinde en az süre yoktur. "Tarama gerekli" işareti her kopyanın belleğindedir; kilit tutulsaydı işi olmayan kopya, işi olanı bekletirdi. Bu yüzden iki kopya açılışta birer kez tarayabilir.
- Yeni `@Scheduled` metoda `@SchedulerLock` yazılmazsa `SchedulerLockIntegrationTest` hata verir.
- ShedLock 7.x Spring Boot 4 ister; Spring Boot 3.5 ile 6.12 kullanılır.

**İstek sınırı (Bucket4j).** `@RateLimited` yazan uç noktada her kullanıcının bir kovası vardır. Kova dolu başlar, her istek bir hak düşer, haklar dakikaya yayılarak geri gelir. Hak kalmayınca 429 döner.

| Grup | Dakikada | Uç noktalar |
|---|---|---|
| `CLIENT_ERROR` | 10 | Arayüz hata bildirimi (log'un şişirilmesini önler) |
| `EXPORT` | 20 | CSV, ZIP ve PDF |
| `REPORT` | 60 | Raporlar, pano, yaşlandırma, "Neden bu rakam?" |
| `SEARCH` | 120 | Cari, ürün ve fatura arama |

Sayaçlar bellektedir: istek başına veritabanına gidilmez, ama sınır kopya başınadır. 5 kopyada bir kullanıcı toplam en çok 5 kat istek yapabilir. Amaç kesin kota değil, tek kullanıcının sistemi yormasını önlemektir. CI'daki k6 testi tek kullanıcıyla saniyede 30 istek attığı için arama ve rapor sınırı yalnızca o testte yükseltilir.

**Sağlık göstergeleri.** SMTP, IMAP ve entegratör `/actuator/health/external` grubundadır ve yalnızca `YONETICI` görür. Arıza `DOWN` yerine `UNREACHABLE` olarak bildirilir; Spring Boot bu durumu yalnızca external grubunda tanır. Böylece posta sunucusu kapanınca `/actuator/health`, liveness ve readiness `UP` kalır, Kubernetes uygulamayı yeniden başlatmaz. Sonuç 30 saniye saklanır. Posta kutusu tanımlı değilse durum `NOT_CONFIGURED` olur, arıza sayılmaz.

Testler: `SchedulerLockIntegrationTest`, `RateLimitIntegrationTest`, `RateLimitPropertiesTest`, `ExternalHealthIntegrationTest`, `ExternalHealthIndicatorTest`, `ImapHealthIndicatorTest`.

## Raporlar ve veri geçişi (S9)

- **Raporlar** (`report` paketi): toplamalar SQL'de (`JdbcTemplate`) yapılır; JPA ile satır satır toplama yapılmaz (performans hedefi < 2 sn). Muhasebe etkisi olan durumlar tek bir sabitte (`POSTED`) tanımlıdır; iade faturaları eksi yönlü, tutarlar belge kuru ile TL'dir.
- **CSV**: `CsvWriter` Türkçe Excel'in doğrudan açabileceği biçimde yazar (UTF-8 BOM, `;`, virgüllü ondalık, gg.aa.yyyy). `=`, `+`, `-`, `@` ile başlayan metinlerin başına `'` eklenir (CSV/formül enjeksiyonu). Mali müşavir paketi `ZipOutputStream` ile bellekte üretilir.
- **Veri geçişi** (`migration` paketi): (1) dosya `CsvReader` ile okunur, ayraç başlıktan tespit edilir; (2) tüm satırlar veritabanına yazılmadan doğrulanır (kod/VKN tekilliği, kontrol haneleri, tanımlı birim/KDV/döviz, ikinci açılış engeli); (3) hata yoksa `TransactionTemplate` ile tek transaction'da yazılır; (4) dosyanın kontrol toplamı ile veritabanından okunan toplam karşılaştırılır, tutmazsa transaction geri alınır; (5) paket kaydı ve satır hataları her durumda ayrı transaction'da saklanır. Aynı dosya SHA-256 ile tanınır.
- **Geri alma**: aktarılan kayıtlar `migration_batch_id` ile işaretlidir. Geri alma bu kayıtları siler (açılış kayıtları için ters kayıt yerine silme, çünkü paket "hiç aktarılmamış" sayılır). Kayıt başka belgede kullanılmışsa yabancı anahtar ihlali iş kuralı hatasına çevrilir; stok veya kasa bakiyesinin eksiye düşeceği durumlar önceden kontrol edilir.

## Şube, bölge ve SKT (S16)

- **Kim nereyi görür** (`BranchScope`): bölge müdürü kendi bölgesinin şubelerini, şubeye atanan depo çalışanı kendi şubesini görür. Rol jetondan (Keycloak), alan `app_user` tablosundan gelir. Bölgesi atanmamış bölge müdürü hiçbir şube görmez; eksik ayar fazla yetki vermez.
- **Partisiz hareket olmaz** (BR-30): tarih takibi açık üründe alış faturası, alış irsaliyesi, açılış ve sayım parti ister. Kural tek yerdedir: `LotService.receive`.
- **Çıkışta tarihi en yakın parti önce gider** (FEFO, `LotService.allocate`). Miktar bir partiye sığmazsa çıkış birden çok harekete bölünür. Başka parti seçilirse gerekçe zorunludur ve harekette saklanır.
- **Tarihi geçen parti** (BR-29): STT geçtiyse satış durur, yalnızca imha edilir. TETT geçtiyse parti ayrılır; yönetici gerekçe yazarak satışa açabilir.
- **Eşzamanlı çıkış:** ürün satırı `SELECT ... FOR UPDATE` ile kilitlenir. İkinci işlem birincinin bitmesini bekler ve kalan miktarı görür. `LotIntegrationTest`, 10 adetlik partiden aynı anda 8 kişinin 3'er adet çıkarmasını dener: üçü geçer, stok eksiye düşmez.
- **Neden şubeden hızlı transfer yok?** Şubeden çıkış yetkili onayı ister (TRF-02).

## Gün sonu satışı ve transfer önerisi (S17)

**Satıştan öneriye yol:** şubenin gün sonu CSV dosyası → `BranchSalesService` stoktan düşer → `ExpiryForecastService` satış hızını ve partileri toplar → `TransferPlanner` elde kalacak miktarı ve öneriyi hesaplar → `TransferProposalService` öneriyi açar ve jBPM sürecini başlatır.

| Sınıf | Görevi |
|---|---|
| `TransferPlanner` | Saf hesap; veritabanı bilmez. İş analizindeki örnek (120 koli, günde 5 satış, 9 gün; öneri 70 koli) birim testidir |
| `ExpiryForecastService` | Satış hızı ve partiler. Kaçak Radarı (KR-11) ile öneri aynı sınıfı kullanır, iki ekran farklı sayı göstermez |
| `TransferService` | Onay, sevk, teslim, fark açıklama. Yetki ve stok hareketleri buradadır |
| `TransferWorkflow` | jBPM'e bağlanan tek sınıf |
| `BranchSalesService` | Dosya denetimi ve satış hareketleri |

![Transfer süreci](img/subeler-arasi-transfer.png)

- **Satış hızı:** gün sonu dosyası gelen günlerin ortalaması. Stoğu olmayan gün sayılmaz, yoksa rafı boş şube "az satıyor" sanılır. Dosyası gelmeyen gün sıfır satış değil, bilinmeyen gündür.
- **Elde kalacak miktar:** partiler tarih sırasıyla satılır; önceki partiye giden satış sonrakine sayılmaz.
- **Alıcının yeri:** alıcının kendi malı da elde kalmayacak kadar mal önerilir. Yolda geçen gün düşülür, yoldaki mal alıcının stoğuna sayılır.
- **Öneri çıkmayan durumlar:** başka bölge, kurtarılan tutarın taşıma masrafından az olması, maliyeti bilinmeyen ürün, daha önce reddedilmiş aynı yol.
- **Öneri güncel kalır:** yeni satış dosyası ve gece görevi (02:45) hesabı yeniler. Gerek kalmayan öneri geri çekilir, onaylanan öneri değişmez.
- **Yoldaki mal** (BR-31): çıkış hareketi sevkte, giriş hareketi teslimde yazılır. Arada iki şubenin stoğunda da görünmez, satılamaz.
- **Eksik teslim:** eksik miktar önce gönderene geri yazılır, sonra fire veya sayım farkı olarak düşülür. Fire o günkü ortalama maliyetle değerlenir.
- **Süre aşımı** (AKS-02): bölge müdürü 24 saat içinde karar vermezse `TransferScheduler` adımı `SURE_DOLDU` ile kapatır, şema işi yöneticiye geçirir.
- **Fatura neden yok?** Kendi şubesine mal göndermek satış değildir; sevk irsaliyesi yeter (BR-33). Bayi markete ise fatura kesilir.
- **Aynı anda işlem:** transfer satırı ve ürün satırı kilitlenir; iki kişi aynı transferi sevk edemez. Dosya yükleme ve öneri yenileme PostgreSQL danışma kilidiyle sıraya girer.
