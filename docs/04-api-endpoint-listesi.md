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

## Cari — `/api/v1/parties` (S3)

| Metot | Endpoint | Parametreler | Açıklama | Yetki |
|---|---|---|---|---|
| GET | `/api/v1/parties` | `q` (kod/unvan/ad/VKN), `role` (`CUSTOMER`\|`SUPPLIER`\|`BOTH`), `active` (bool), `page`, `size` (≤100) | Sayfalı arama; `role=CUSTOMER` "her ikisi" olanları da getirir | Tüm roller |
| GET | `/api/v1/parties/{id}` | — | Detay: adresler, iletişim kişileri, bakiye ve risk | Tüm roller |
| POST | `/api/v1/parties` | gövde: `PartyRequest` | Cari oluşturur → `201` | YONETICI, MUHASEBE, SATIS (yalnızca müşteri) |
| PUT | `/api/v1/parties/{id}` | gövde: `PartyRequest` + `version` | Günceller; adres/kişi listeleri tamamen değiştirilir. Eski `version` → `409 CONCURRENT_UPDATE` | YONETICI, MUHASEBE, SATIS (yalnızca müşteri) |
| POST | `/api/v1/parties/{id}/deactivate` · `/activate` | — | Pasife alır / aktifleştirir (CAR-10) | YONETICI, MUHASEBE |
| POST | `/api/v1/parties/{id}/e-invoice-check` | — | e-Fatura mükellefiyet sorgusu (mock GİB listesi) | YONETICI, MUHASEBE, SATIS |
| GET | `/api/v1/parties/{id}/statement` | `from`, `to` (ISO tarih; varsayılan yıl başı → bugün) | Ekstre: devreden bakiye, hareketler, yürüyen bakiye (TL) | YONETICI, MUHASEBE, SATIS (yalnızca müşteri) |
| POST | `/api/v1/parties/{id}/transactions` | gövde: `TransactionRequest` | Elle hareket: yalnızca `OPENING` / `ADJUSTMENT` → `201` | YONETICI, MUHASEBE |

**İş kuralları:** VKN/TCKN algoritmik kontrol (400, alan `taxId`), aynı VKN/TCKN veya kod ile ikinci kart (409 `CONFLICT`, nihai tüketici `11111111111` hariç), risk limitini yalnızca YONETICI belirler/değiştirir (403), pasif cariye hareket girilemez (422). Oluşturma, güncelleme, risk limiti değişikliği, aktif/pasif ve elle hareket `audit_log` tablosuna yazılır.

**Örnek istek:** `POST /api/v1/parties`

```json
{
  "code": "M0001",
  "partyRole": "CUSTOMER",
  "legalType": "CORPORATE",
  "title": "Örnek Ticaret A.Ş.",
  "taxId": "1234567890",
  "taxOffice": "Sakarya",
  "currencyCode": "TRY",
  "paymentTermDays": 30,
  "email": "muhasebe@ornek.com",
  "addresses": [
    { "addressType": "BILLING", "addressLine": "Esentepe Kampüsü", "district": "Serdivan", "city": "Sakarya", "isDefault": true }
  ],
  "contacts": [ { "fullName": "Ali Veli", "jobTitle": "Satın alma", "email": "ali@ornek.com" } ]
}
```

**Örnek yanıt (kısaltılmış):** `GET /api/v1/parties/12`

```json
{
  "success": true,
  "data": {
    "id": 12, "code": "M0001", "displayName": "Örnek Ticaret A.Ş.", "partyRole": "CUSTOMER",
    "taxId": "1234567890", "eInvoiceRegistered": true, "eInvoiceAlias": "urn:mail:defaultpk@vkn1234567890.mock",
    "version": 3,
    "balance": { "balance": 1299.50, "riskLimit": 50000.00, "availableRisk": 48700.50, "riskExceeded": false },
    "addresses": [ … ], "contacts": [ … ]
  }
}
```

**Örnek istek:** `POST /api/v1/parties/12/transactions`

```json
{ "sourceType": "OPENING", "side": "DEBIT", "txnDate": "2027-01-01", "amount": 1500.00, "description": "Açılış bakiyesi" }
```

**Örnek yanıt (kısaltılmış):** `GET /api/v1/parties/12/statement?from=2027-02-01&to=2027-12-31`

```json
{
  "success": true,
  "data": {
    "openingBalance": 1500.00, "totalDebit": 0.00, "totalCredit": 200.50, "closingBalance": 1299.50,
    "lines": [ { "txnDate": "2027-02-10", "sourceType": "ADJUSTMENT", "description": "Fiyat farkı", "debit": 0.00, "credit": 200.50, "balance": 1299.50 } ]
  }
}
```

## Stok — ürünler, depolar, hareketler (S4)

| Metot | Endpoint | Parametreler | Açıklama | Yetki |
|---|---|---|---|---|
| GET | `/api/v1/warehouses` | — | Depolar | Tüm roller |
| POST / PUT | `/api/v1/warehouses` · `/{id}` | gövde: `code`, `name`, `address` | Depo oluştur / güncelle | DEPO, YONETICI |
| POST | `/api/v1/warehouses/{id}/deactivate` · `/activate` | — | Pasif depoya hareket girilemez | DEPO, YONETICI |
| GET | `/api/v1/products` | `q` (kod/ad/barkod), `type` (`GOODS`\|`SERVICE`), `active`, `page`, `size` | Sayfalı ürün arama | Tüm roller |
| GET | `/api/v1/products/{id}` | — | Detay + depo bazında stok, toplam, minimum altında mı | Tüm roller |
| POST / PUT | `/api/v1/products` · `/{id}` | gövde: `ProductRequest` (+`version`) | Ürün/hizmet kartı. Hizmet stok takip edilmez; stokta miktarı olan ürünün birimi değişmez | DEPO, YONETICI |
| POST | `/api/v1/products/{id}/deactivate` · `/activate` | — | Pasif ürünle belge düzenlenemez | DEPO, YONETICI |
| GET | `/api/v1/stock/balances` | `warehouseId`, `productId` (isteğe bağlı) | Ürün + depo bazında anlık stok | Tüm roller |
| GET | `/api/v1/stock/below-minimum` | — | Minimum stok altındaki ürünler (tüm depolar toplamı) | Tüm roller |
| GET | `/api/v1/stock/movements` | `productId` veya `warehouseId`, `page`, `size` | Hareket geçmişi (belge izi: `despatchLineId`, `transferGroup`) | Tüm roller |
| POST | `/api/v1/stock/movements` | gövde: `productId`, `warehouseId`, `movementType` (`OPENING`\|`COUNT_ADJ`), `movementDate`, `quantity` (sayımda ±), `unitCost`, `description` | Elle hareket → `201` | DEPO |
| POST | `/api/v1/stock/transfers` | gövde: `fromWarehouseId`, `toWarehouseId`, `movementDate`, `lines[{productId, quantity}]` | Depolar arası transfer (çıkış + giriş, aynı `transferGroup`) → `201` | DEPO |

**Örnek yanıt:** `GET /api/v1/stock/balances?productId=7`

```json
{
  "success": true,
  "data": [
    { "productId": 7, "productCode": "VIDA-M6", "productName": "M6 vida", "unitCode": "ADET",
      "warehouseId": 1, "warehouseCode": "MERKEZ", "warehouseName": "Merkez Depo", "quantity": 70.0000, "minStock": 100.0000 },
    { "productId": 7, "productCode": "VIDA-M6", "productName": "M6 vida", "unitCode": "ADET",
      "warehouseId": 2, "warehouseCode": "SUBE", "warehouseName": "Şube Deposu", "quantity": 30.0000, "minStock": 100.0000 }
  ]
}
```

## İrsaliye — `/api/v1/despatches` (S4)

| Metot | Endpoint | Parametreler | Açıklama | Yetki |
|---|---|---|---|---|
| GET | `/api/v1/despatches` | `direction` (`OUT`\|`IN`), `status`, `partyId`, `page`, `size` | Liste | Tüm roller |
| GET | `/api/v1/despatches/{id}` | — | Detay ve kalemler | Tüm roller |
| POST | `/api/v1/despatches` | gövde: `DespatchRequest` | Taslak oluşturur (stok etkilemez) → `201` | DEPO; SATIS yalnızca `OUT` |
| PUT | `/api/v1/despatches/{id}` | gövde: `DespatchRequest` + `version` | Yalnızca taslak düzenlenir | DEPO; SATIS yalnızca `OUT` |
| POST | `/api/v1/despatches/{id}/approve` | — | Onay: stok hareketleri oluşur; satış irsaliyesine `IRS<yıl><9 hane>` numarası verilir. Yetersiz stok → `422` | DEPO |
| POST | `/api/v1/despatches/{id}/cancel` | — | Taslak doğrudan; onaylı irsaliye ters kayıtla iptal. Faturalanmış irsaliye iptal edilemez | DEPO |

**Kurallar:** Satış irsaliyesi yalnızca müşteriye, alış irsaliyesi yalnızca tedarikçiye; pasif cari/ürün/depo kullanılamaz; alış irsaliyesinde tedarikçinin irsaliye numarası zorunlu ve tedarikçi bazında tekil; hizmet kalemleri stok hareketi üretmez; negatif stok `stock.allowNegative` parametresine bağlı (varsayılan kapalı).

**Örnek istek:** `POST /api/v1/despatches`

```json
{
  "direction": "OUT",
  "partyId": 12,
  "warehouseId": 1,
  "despatchDate": "2027-03-01",
  "description": "Mart sevkiyatı",
  "lines": [ { "productId": 7, "quantity": 20 } ]
}
```

**Örnek hata:** `POST /api/v1/despatches/5/approve`

```json
{
  "success": false,
  "error": { "code": "BUSINESS_RULE_VIOLATION", "message": "Yetersiz stok: VIDA-M6 - M6 vida depoda 50 ADET var, 60 isteniyor (BR-14)" }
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
| S5 | Fatura | `/invoices`, `POST /invoices/{id}/approve`, `/send`, `/cancel`, `GET /invoices/{id}/ubl` |
| S6 | Gelen kutusu | `/inbox`, `POST /inbox/{id}/accept`, `/reject`, `/register` |
| S7 | Finans | `/treasury-accounts`, `/payments`, `POST /payments/{id}/allocations`, `/cheques` |
| S9 | Raporlar | `/reports/...`, `POST /migrations/{entity}?dryRun=true` |
