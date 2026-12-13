# API Endpoint Listesi

> Her sprintte güncellenir. Canlı ve tam liste: çalışan uygulamada `http://localhost:8080/swagger-ui`.
> Yanıt formatı ve hata kodları: [Teknik Analiz §3](03-teknik-analiz-dokumani.md#3-api-standartları).

## Kimlik doğrulama

Tüm `/api/**` uç noktaları `Authorization: Bearer <Keycloak access token>` başlığı ister.
Token yoksa/geçersizse `401 UNAUTHORIZED`, rol yetmiyorsa `403 FORBIDDEN` döner.

## Oturum — `/api/v1/me` (S2)

| Metot | Endpoint | Parametreler | Açıklama | Yetki |
|---|---|---|---|---|
| GET | `/api/v1/me` | — | Oturumdaki kullanıcı ve uygulama rolleri; kullanıcıyı `app_user` tablosuna eşitler | Giriş yapmış herkes |

**Örnek:** `GET /api/v1/me`

```json
{
  "success": true,
  "data": {
    "id": 3,
    "username": "muhasebe",
    "fullName": "Mehmet Demir",
    "email": "muhasebe@erp.local",
    "roles": ["MUHASEBE"]
  },
  "requestId": "…",
  "timestamp": "…"
}
```

**Örnek:** token olmadan

```json
{
  "success": false,
  "error": { "code": "UNAUTHORIZED", "message": "Oturum açmanız gerekiyor veya oturumunuzun süresi doldu" },
  "requestId": "…",
  "timestamp": "…"
}
```

## Tanımlar — `/api/v1/definitions` (S1)

| Metot | Endpoint | Parametreler | Açıklama | Yetki |
|---|---|---|---|---|
| GET | `/api/v1/definitions/units` | — | Birimleri koda göre sıralı listeler | YONETICI, MUHASEBE, SATIS, DEPO |
| GET | `/api/v1/definitions/units/{id}` | `id` (path, sayı) | Birim detayı; yoksa `404 NOT_FOUND` | YONETICI, MUHASEBE, SATIS, DEPO |
| GET | `/api/v1/definitions/vat-rates` | `activeOnly` (query, boolean, varsayılan `false`) | KDV oranlarını orana göre sıralı listeler | YONETICI, MUHASEBE, SATIS, DEPO |
| GET | `/api/v1/definitions/currencies` | — | Para birimlerini listeler | YONETICI, MUHASEBE, SATIS, DEPO |

**Örnek:** `GET /api/v1/definitions/units/1`

```json
{
  "success": true,
  "data": { "id": 1, "code": "ADET", "name": "Adet", "ublCode": "C62" },
  "requestId": "3f1c9a2e-7b1d-4c55-9a0e-1f2b3c4d5e6f",
  "timestamp": "2027-01-15T09:30:12.345Z"
}
```

**Örnek:** `GET /api/v1/definitions/units/9999`

```json
{
  "success": false,
  "error": { "code": "NOT_FOUND", "message": "Birim bulunamadı: 9999" },
  "requestId": "8b0d…",
  "timestamp": "2027-01-15T09:30:13.001Z"
}
```

**Örnek:** `GET /api/v1/definitions/vat-rates?activeOnly=true`

```json
{
  "success": true,
  "data": [
    { "id": 1, "rate": 0.00,  "name": "KDV %0",  "active": true },
    { "id": 2, "rate": 1.00,  "name": "KDV %1",  "active": true },
    { "id": 3, "rate": 10.00, "name": "KDV %10", "active": true },
    { "id": 4, "rate": 20.00, "name": "KDV %20", "active": true }
  ],
  "requestId": "…",
  "timestamp": "…"
}
```

## Sistem

| Metot | Endpoint | Açıklama |
|---|---|---|
| GET | `/actuator/health` | Uygulama ve veritabanı sağlık durumu (`{"status":"UP"}`) |
| GET | `/actuator/health/liveness`, `/actuator/health/readiness` | Container probları |
| GET | `/api-docs` | OpenAPI 3 JSON |
| GET | `/swagger-ui` | Etkileşimli API belgesi |

## Planlanan (özet)

| Sprint | Kaynak | Ana uç noktalar |
|---|---|---|
| S3 | Cari | `GET/POST /parties`, `GET/PUT /parties/{id}`, `GET /parties/{id}/transactions`, `GET /parties/{id}/statement`, `POST /parties/{id}/e-invoice-check` |
| S4 | Stok | `/products`, `/warehouses`, `/stock-movements`, `/despatches`, `GET /stock/balances` |
| S5 | Fatura | `/invoices`, `POST /invoices/{id}/approve`, `/send`, `/cancel`, `GET /invoices/{id}/ubl` |
| S6 | Gelen kutusu | `/inbox`, `POST /inbox/{id}/accept`, `/reject`, `/register` |
| S7 | Finans | `/treasury-accounts`, `/payments`, `POST /payments/{id}/allocations`, `/cheques` |
| S9 | Raporlar | `/reports/...`, `POST /migrations/{entity}?dryRun=true` |
