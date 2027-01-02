# API Endpoint Listesi

> Her sprintte güncellenir. Canlı ve tam liste: çalışan uygulamada `http://localhost:8080/swagger-ui`.
> Yanıt formatı ve hata kodları: [Teknik Analiz §3](03-teknik-analiz-dokumani.md#3-api-standartları).

## İzlenebilirlik başlıkları (S8)

Her yanıt `X-Request-Id` ve `X-Trace-Id` başlıklarını taşır; gövdede `requestId` ve `traceId` alanları vardır. İstemci W3C `traceparent` başlığı gönderirse iz sürdürülür (aynı trace id döner). `traceId`, OpenSearch Dashboards'ta log (`trace.id`) ve trace (`traceId`) aramasında kullanılır.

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
| POST | `/api/v1/parties/{id}/e-invoice-check` | — | e-Fatura mükellefiyet sorgusu (mock GİB listesi). Servise ulaşılamazsa `422`, karttaki önceki sonuç değişmez (ENT-04) | YONETICI, MUHASEBE, SATIS |
| GET | `/api/v1/parties/{id}/statement` | `from`, `to` (ISO tarih; varsayılan yıl başı → bugün) | Ekstre: devreden bakiye, hareketler, yürüyen bakiye (TL) | YONETICI, MUHASEBE, SATIS (yalnızca müşteri) |
| POST | `/api/v1/parties/{id}/transactions` | gövde: `TransactionRequest`; başlık: `Idempotency-Key` (isteğe bağlı) | Elle hareket: yalnızca `OPENING` / `ADJUSTMENT` → `201` | YONETICI, MUHASEBE |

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

## Finans — kasa, banka, tahsilat, ödeme, çek/senet (S7)

Yetki: kayıt **MUHASEBE**; okuma MUHASEBE ve YONETICI; tahsilat/ödeme listesi ve açık faturalar SATIS'a da açık.

| Metot | Endpoint | Parametreler | Açıklama |
|---|---|---|---|
| GET | `/api/v1/treasury-accounts` | — | Kasa ve banka hesapları, güncel bakiyeleriyle |
| POST / PUT | `/api/v1/treasury-accounts` · `/{id}` | gövde: `code`, `name`, `accountType` (`CASH`\|`BANK`), `currencyCode`, `bankName`, `branchName`, `iban` | Hesap; bankada IBAN (mod 97) doğrulanır ve tekildir |
| POST | `/api/v1/treasury-accounts/{id}/deactivate` · `/activate` | — | Bakiyesi sıfır olmayan hesap pasife alınamaz |
| GET | `/api/v1/treasury-accounts/{id}/statement` | `from`, `to` | Ekstre: devreden, hareketler, yürüyen bakiye (FIN-09) |
| POST | `/api/v1/treasury-accounts/{id}/movements` | gövde: `movementType` (`EXPENSE`\|`INCOME`\|`OPENING`), `movementDate`, `amount`, `description` | Masraf / gelir / açılış. Kasa eksiye düşemez → `422`; aynı anda gelen çıkışlar sıraya girer |
| POST | `/api/v1/treasury-accounts/transfers` | gövde: `fromAccountId`, `toAccountId`, `movementDate`, `amount`; başlık: `Idempotency-Key` (isteğe bağlı) | Virman (aynı para birimi) |
| GET | `/api/v1/payments` | `direction`, `status`, `partyId`, `page`, `size` | Tahsilat ve ödeme fişleri |
| GET | `/api/v1/payments/{id}` | — | Fiş, kapamalar, kapanmamış tutar |
| POST | `/api/v1/payments` | gövde: `PaymentRequest`; başlık: `Idempotency-Key` (isteğe bağlı) | Fiş (`THS…` / `ODM…`): cari + kasa/banka hareketi veya çek/senet; isteğe bağlı kapama (`allocations` veya `autoAllocate`) |
| POST | `/api/v1/payments/{id}/allocations` | gövde: `allocations[]` veya `auto: true` | Kalan tutarı faturalara kapat |
| DELETE | `/api/v1/payments/{id}/allocations/{allocationId}` | — | Kapamayı kaldır |
| POST | `/api/v1/payments/{id}/cancel` | `reason` | İptal: kapamalar kalkar, cari ve kasa/banka ters kaydı, çek/senet geri alınır |
| GET | `/api/v1/parties/{id}/open-invoices` | `direction` (`COLLECTION`\|`PAYMENT`) | Kapanmamış faturalar, en eski vade önce (FIN-05) |
| GET | `/api/v1/finance/aging` | `direction`, `asOf` | Yaşlandırma: vadesi gelmemiş, 1–30, 31–60, 61–90, 90+; onaylı satış iadesi faturasından düşülür (RAP-03) |
| GET | `/api/v1/cheques` | `direction` (`RECEIVED`\|`ISSUED`), `status`, `dueBefore`, `partyId` | Portföy ve vade listesi |
| POST | `/api/v1/cheques/{id}/deposit` · `/collect` · `/bounce` · `/return` · `/pay` | gövde: `accountId`, `date`, `note` | Bankaya ver · tahsil (kasa/banka girişi) · karşılıksız (cari yeniden borçlanır) · müşteriye iade · kendi çekimizi öde |
| GET / POST | `/api/v1/parties/{id}/reconciliations` | gövde: `periodEnd` | Mutabakat listesi / dönem sonu bakiyesiyle gönder (CAR-09) |
| POST | `/api/v1/reconciliations/{id}/respond` | gövde: `confirmed`, `counterpartyBalance`, `note` | Karşı tarafın onayı / itirazı |

**Kurallar:** Bir faturaya kapanan toplam ödenecek tutarı, fişten kapanan toplam fiş tutarını aşamaz; önce fiş, sonra faturalar kilitlenerek kontrol edilir (BR-10) · kapaması olan fatura iptal edilemez · tahsilat yalnızca satış faturalarına, ödeme alış ve iade faturalarına kapatılır · nakit → kasa, havale/kart → banka hesabı · ciro edilen çekin tutarı ödeme tutarına eşit olmalı · cari risk = bakiye + vadesi gelmemiş müşteri çekleri (BR-16); cari detayında vadesi geçmiş tutar da gösterilir.

**`Idempotency-Key`:** İstemcinin form açılınca ürettiği UUID (16-100 karakter). Kabul eden uçlar: `/payments`, `/treasury-accounts/transfers`, `/parties/{id}/transactions`, `/stock/movements`. Aynı anahtar ve aynı gövde yeniden gelirse yeni kayıt oluşmaz, `201` ile ilk kayıt döner. Gövde, uç, cari veya kullanıcı farklıysa `409 CONFLICT`, anahtarın biçimi bozuksa `400`. Başlık yoksa istek korumasız işlenir.

**Örnek istek:** `POST /api/v1/payments` (çekle tahsilat, en eski vadeden otomatik kapama)

```json
{
  "direction": "COLLECTION",
  "method": "CHEQUE",
  "partyId": 12,
  "paymentDate": "2027-03-15",
  "amount": 500.00,
  "document": { "serialNo": "A-102938", "bankName": "Ziraat", "dueDate": "2027-04-30" },
  "autoAllocate": true
}
```

**Örnek yanıt (kısaltılmış):**

```json
{
  "success": true,
  "data": {
    "id": 7, "paymentNo": "THS2027000000007", "direction": "COLLECTION", "method": "CHEQUE", "status": "POSTED",
    "amount": 500.00, "chequeId": 3, "chequeSerialNo": "A-102938",
    "allocatedAmount": 500.00, "unallocatedAmount": 0.00,
    "allocations": [ { "invoiceNo": "EAR2027000000011", "amount": 360.00 }, { "invoiceNo": "EAR2027000000014", "amount": 140.00 } ]
  }
}
```

## Gelen faturalar — `/api/v1/inbox` (S6)

| Metot | Endpoint | Parametreler | Açıklama | Yetki |
|---|---|---|---|---|
| GET | `/api/v1/inbox` | `openOnly` (varsayılan `true`), `status`, `source` (`E_INVOICE`\|`EMAIL`\|`PAPER`), `assignedTo`, `page`, `size` | Gelen kutusu; yanıt süresi yakın olan önce | MUHASEBE, YONETICI, DEPO |
| GET | `/api/v1/inbox/{id}` | — | Detay: satırlar, kontrol sonuçları, eşleşmeler, onay adımları (`steps`) | MUHASEBE, YONETICI, DEPO |
| GET | `/api/v1/inbox/{id}/xml` | — | Gelen e-Faturanın UBL XML'i | MUHASEBE, YONETICI, DEPO |
| POST | `/api/v1/inbox/e-invoices` | gövde: `{ "xml": "<Invoice…>" }` | Entegratörden e-Fatura al (mock). Gönderen ve ürünler otomatik eşleşir; ticari faturada 8 günlük süre başlar → `201` | MUHASEBE, YONETICI |
| POST | `/api/v1/inbox` | gövde: `ManualInboxRequest` | E-posta / kâğıt fatura girişi (dosya önce `/attachments` ile yüklenir) → `201` | MUHASEBE |
| PUT | `/api/v1/inbox/{id}` | gövde: `ManualInboxRequest` | E-posta / kâğıt belgeyi düzelt (açıkken) | MUHASEBE |
| POST | `/api/v1/inbox/{id}/match-party` | `{ "id": cariId }` | Tedarikçiyle eşleştir (VKN aynı olmalı) | MUHASEBE |
| POST | `/api/v1/inbox/{id}/lines/{lineId}/match-product` | `{ "id": ürünId }` | Satırı ürünle eşleştir | MUHASEBE |
| POST | `/api/v1/inbox/{id}/assign` | `{ "id": kullanıcıId }` | Sorumlu ata | MUHASEBE, YONETICI |
| POST | `/api/v1/inbox/{id}/recheck` | — | Kontrolleri yeniden çalıştır | MUHASEBE, YONETICI |
| POST | `/api/v1/inbox/{id}/accept` | — | Kabul. Kontrol hatası (FAIL) varsa `422`; tutar onay limitini aşarsa ve kullanıcı yönetici değilse `PENDING_APPROVAL`; ticari faturada KABUL yanıtı gönderilir. Entegratöre ulaşılamasa da karar kaydedilir; gönderim durumu `response` alanındadır (`PENDING`, `SENT`, `FAILED`). Karar verilmiş belgede `422` | MUHASEBE, YONETICI (onay bekleyende yalnız YONETICI) |
| POST | `/api/v1/inbox/{id}/reject` | `{ "reason": "…" }` (zorunlu) | Ret; ticari faturada RED yanıtı; süre dolduysa `422` | MUHASEBE, YONETICI |
| POST | `/api/v1/inbox/{id}/resend-response` | — | Entegratörün geri çevirdiği (`FAILED`) yanıtı yeniden gönder (ENT-03); diğer durumlarda `422` | MUHASEBE, YONETICI |
| POST | `/api/v1/inbox/{id}/register` | `{ "warehouseId": 1, "receiveStock": true, "lots": [{ "lineId": 7, "lotNo": "P1", "expiryDate": "2027-01-10" }] }` | Kabul edilmiş belgeden alış faturası (`REGISTERED`): cari alacak + (istenirse) stok girişi | MUHASEBE |
| POST | `/api/v1/inbox/auto-accept-expired` | `asOf` (ISO tarih, isteğe bağlı) | Süresi dolan ticari faturaları (gelen + giden) kabul edilmiş say; günlük görev de çalıştırır | YONETICI |
| POST | `/api/v1/attachments` | multipart `file` | Dosya yükle (PDF, XML, PNG, JPEG; ≤10 MB) → `201` | MUHASEBE, YONETICI |
| GET | `/api/v1/attachments/{id}` | — | Dosyayı indir | MUHASEBE, YONETICI, DEPO |
| GET | `/api/v1/users` | — | Aktif kullanıcılar (atama için) | MUHASEBE, YONETICI |
| GET | `/api/v1/inbox-mail` · `/{id}` | `openOnly` (varsayılan `true`), `page`, `size` | E-postayla gelen ekler (S15) | MUHASEBE, YONETICI |
| GET | `/api/v1/inbox-mail/state` | — | Posta kutusu tanımlı mı, son okuma, hata, bekleyen sayısı | MUHASEBE, YONETICI |
| POST | `/api/v1/inbox-mail/fetch` | — | Kutuyu şimdi oku → `{ mails, files, failed }` | MUHASEBE |
| POST | `/api/v1/inbox-mail/{id}/release` | — | Gönderen tanındı: e-postanın karantinadaki ekleri işlenir | MUHASEBE |
| POST | `/api/v1/inbox-mail/{id}/complete` | gövde: `ManualInboxRequest` | PDF'in bilgilerini gir → gelen belge, `201` | MUHASEBE |
| POST | `/api/v1/inbox-mail/{id}/dismiss` | — | Fatura değil: listeden kaldır | MUHASEBE |

**Kontroller:** `PARTY_MATCH`, `DUPLICATE` (BR-12), `TOTALS`, `VAT_CALC`, `PRODUCT_MATCH`, `DESPATCH_MATCH`, `DEADLINE` — sonuç `PASS` / `WARN` / `FAIL`. `FAIL` (süre hariç) kabulü engeller.

**Onay adımları (`steps`, AKS-03):** `[{ nodeId, name, role, enteredAt, completedAt, completedByName, result }]`. `completedAt` yoksa belge o adımda, `role` rolünde bekliyor. `result`: `KABUL`, `RED`, `SURE_DOLDU` (sistem), `AKTARILDI`. Akış için bkz. [Teknik Analiz §7](03-teknik-analiz-dokumani.md#7-iş-akışı-jbpm-s14).

**Örnek yanıt (kısaltılmış):** `POST /api/v1/inbox/e-invoices`

```json
{
  "success": true,
  "data": {
    "id": 14, "source": "E_INVOICE", "status": "IN_REVIEW", "invoiceNo": "TED2027000000101",
    "senderTaxId": "2718281825", "partyId": 31, "profile": "TICARIFATURA",
    "payableAmount": 360.00, "responseDeadline": "2027-03-09", "daysLeft": 8,
    "approvalRequired": false, "approvalLimit": 50000,
    "checks": [
      { "code": "PARTY_MATCH", "result": "PASS", "message": "Tedarikçi kartıyla eşleşti" },
      { "code": "DUPLICATE", "result": "PASS", "message": "Mükerrer değil" },
      { "code": "DESPATCH_MATCH", "result": "WARN", "message": "±7 gün içinde onaylı alış irsaliyesi bulunamadı" }
    ]
  }
}
```

## Satış faturası — `/api/v1/invoices` (S5)

| Metot | Endpoint | Parametreler | Açıklama | Yetki |
|---|---|---|---|---|
| GET | `/api/v1/invoices` | `q` (fatura no), `status`, `partyId`, `page`, `size` | Satış faturaları | MUHASEBE, SATIS, YONETICI |
| GET | `/api/v1/invoices/{id}` | — | Detay: kalemler, toplamlar, durum tarihçesi, gönderim denemeleri | MUHASEBE, SATIS, YONETICI |
| GET | `/api/v1/invoices/{id}/ubl` | — | UBL-TR XML (yalnızca onaylı fatura) | MUHASEBE, SATIS, YONETICI |
| POST | `/api/v1/invoices` | gövde: `InvoiceRequest` | Taslak → `201`. Ürün seçilirse birim/fiyat/KDV karttan gelir | MUHASEBE, SATIS |
| PUT | `/api/v1/invoices/{id}` | gövde: `InvoiceRequest` + `version` | Yalnızca taslak | MUHASEBE, SATIS |
| DELETE | `/api/v1/invoices/{id}` | — | Taslağı siler | MUHASEBE, SATIS |
| POST | `/api/v1/invoices/from-despatches` | gövde: `despatchIds[]`, `issueDate` | Onaylı satış irsaliyelerinin faturalanmamış kalemlerinden taslak → `201` | MUHASEBE, SATIS |
| POST | `/api/v1/invoices/{id}/returns` | gövde: `issueDate`, `warehouseId`, `lines[{originalLineId, quantity}]` | Bu faturaya bağlı iade taslağı; iade miktarı satılanı aşamaz → `201` | MUHASEBE, SATIS |
| POST | `/api/v1/invoices/{id}/approve` | — | Onay: e-Fatura/e-Arşiv seçimi, numara + ETTN, stok çıkışı, cari borç, irsaliye faturalanan miktarı. Mükellefiyet sorgulanamazsa `422`, fatura taslak kalır (ENT-04) | MUHASEBE, YONETICI |
| POST | `/api/v1/invoices/{id}/send` | — | Entegratöre gönder / yeniden gönder (`SENT` veya `ERROR`). Yanıt gelmezse son gönderim `PENDING` kalır, fatura durumu değişmez; sonuç belli olana kadar yeniden gönderim ve iptal `422` döner (ENT-02) | MUHASEBE, YONETICI |
| POST | `/api/v1/invoices/{id}/refresh-status` | — | Teslim durumunu sorgula (`SENT` → `DELIVERED`) | MUHASEBE, SATIS, YONETICI |
| POST | `/api/v1/invoices/{id}/receiver-response` | gövde: `accepted`, `reason` (retde zorunlu) | Ticari faturaya alıcı yanıtı; ret → stok ve cari ters kaydı | MUHASEBE, YONETICI |
| POST | `/api/v1/invoices/{id}/cancel` | `reason` (query, isteğe bağlı) | İptal + ters kayıt. Alıcıya iletilmiş e-Fatura iptal edilemez (iade düzenlenir) | MUHASEBE, YONETICI |

**Onay kuralları:** alıcı e-Fatura mükellefiyse `E_INVOICE` (senaryo: istenen ya da `invoice.defaultProfile`; iade her zaman `TEMELFATURA`), değilse `E_ARCHIVE` / `EARSIVFATURA` (BR-06) · numara `önek + yıl + 9 hane`, önekler `invoice.prefix.*` parametresinde (BR-03) · fatura tarihi serideki son faturadan önce olamaz (BR-04) · risk limiti aşımı `risk.blockOnExceed` açıksa yalnızca YONETICI onaylar, kapalıysa uyarı tarihçeye yazılır (CAR-07) · irsaliyeden 7 günden sonra düzenlenen fatura için uyarı (BR-05) · irsaliyeli kalemler stoğu tekrar düşürmez (STK-06) · yetersiz stok `422`.

**Örnek istek:** `POST /api/v1/invoices`

```json
{
  "partyId": 12,
  "issueDate": "2027-03-01",
  "warehouseId": 1,
  "profile": "TICARIFATURA",
  "lines": [
    { "productId": 7, "quantity": 2, "discountRate": 10 },
    { "description": "Kurulum hizmeti", "quantity": 1, "unitId": 6, "unitPrice": 500, "vatRate": 20 }
  ]
}
```

**Örnek yanıt (kısaltılmış):** `POST /api/v1/invoices/31/approve`

```json
{
  "success": true,
  "data": {
    "id": 31, "invoiceNo": "ERP2027000000004", "ettn": "6f1c…", "status": "APPROVED",
    "documentKind": "E_INVOICE", "profile": "TICARIFATURA", "invoiceType": "SATIS",
    "lineExtensionAmount": 700.00, "discountTotal": 20.00, "taxExclusiveAmount": 680.00,
    "vatTotal": 136.00, "withholdingTotal": 0.00, "payableAmount": 816.00,
    "history": [ { "fromStatus": "DRAFT", "toStatus": "APPROVED", "note": "E_INVOICE / TICARIFATURA" } ]
  }
}
```

**Durumlar:** `DRAFT` → `APPROVED` → `SENT` → `DELIVERED` → (`ACCEPTED` | `REJECTED`); gönderim hatasında `ERROR` (yeniden gönderilebilir); `CANCELLED`.

## Stok — ürünler, depolar, hareketler (S4)

| Metot | Endpoint | Parametreler | Açıklama | Yetki |
|---|---|---|---|---|
| GET | `/api/v1/warehouses` | — | Depolar | Tüm roller |
| POST / PUT | `/api/v1/warehouses` · `/{id}` | gövde: `code`, `name`, `address`, `kind` (`CENTRAL`\|`BRANCH`), `regionId` (şubede zorunlu) | Depo veya şube oluştur / güncelle | DEPO (merkez), YONETICI |
| POST | `/api/v1/warehouses/{id}/deactivate` · `/activate` | — | Pasif depoya hareket girilemez | DEPO, YONETICI |
| GET | `/api/v1/products` | `q` (kod/ad/barkod), `type` (`GOODS`\|`SERVICE`), `active`, `page`, `size` | Sayfalı ürün arama; satış fiyatı ve KDV oranı da döner | Tüm roller |
| GET | `/api/v1/products/{id}` | — | Detay + depo bazında stok, toplam, minimum altında mı. Yalnızca SATIS rolü olana `purchasePrice` dönmez (MAL-03) | Tüm roller |
| POST / PUT | `/api/v1/products` · `/{id}` | gövde: `ProductRequest` (+`version`) | Ürün/hizmet kartı. Hizmet stok takip edilmez; stokta miktarı olan ürünün birimi değişmez | DEPO, YONETICI |
| POST | `/api/v1/products/{id}/deactivate` · `/activate` | — | Pasif ürünle belge düzenlenemez | DEPO, YONETICI |
| GET | `/api/v1/stock/balances` | `warehouseId`, `productId` (isteğe bağlı) | Ürün + depo bazında anlık stok | Tüm roller |
| GET | `/api/v1/stock/below-minimum` | — | Minimum stok altındaki ürünler (tüm depolar toplamı) | Tüm roller |
| GET | `/api/v1/stock/movements` | `productId` veya `warehouseId`, `page`, `size` | Hareket geçmişi (belge izi: `despatchLineId`, `transferGroup`) | Tüm roller |
| POST | `/api/v1/stock/movements` | gövde: `productId`, `warehouseId`, `movementType` (`OPENING`\|`COUNT_ADJ`), `movementDate`, `quantity` (sayımda ±), `unitCost`, `description`; başlık: `Idempotency-Key` (isteğe bağlı) | Elle hareket → `201` | DEPO |
| POST | `/api/v1/stock/transfers` | gövde: `fromWarehouseId`, `toWarehouseId`, `movementDate`, `lines[{productId, quantity}]` | Merkez depoları arası transfer (çıkış + giriş, aynı `transferGroup`) → `201`. Şubeye veya şubeden `422`: `/transfers` kullanılır | DEPO |
| GET | `/api/v1/stock/lots` | `productId`, `warehouseId`, `status` (`OK,NEAR,SEPARATED,ALLOWED,EXPIRED`) | Stoktaki partiler, tarihi en yakın olan önce (SKT-01) | Tüm roller, BOLGE_MUDURU |
| POST | `/api/v1/stock/lots/waste` | gövde: `lotId`, `warehouseId`, `quantity`, `description` | İmha: fire hareketi (SKT-04) | DEPO |
| POST | `/api/v1/stock/lots/{id}/allow-sale` | gövde: `note` | TETT'si geçen partiyi satışa açar; STT için `422` (BR-29) | YONETICI |
| POST | `/api/v1/branch-sales` | çok parçalı: `file` (CSV: `sube_kodu;tarih;urun_kodu;miktar;tutar`) | Gün sonu satışını işler → `201`. Aynı dosya `409`, hatalı satır `400` ve hiçbir satır yazılmaz (SUB-02) | DEPO (kendi şubesi), MUHASEBE |
| GET | `/api/v1/branch-sales` | — | İşlenen son 100 dosya | YONETICI, MUHASEBE, DEPO, BOLGE_MUDURU |
| GET | `/api/v1/transfers` · `/{id}` | `status` (virgülle birden çok) | Transferler; ayrıntıda hesap, adımlar ve `actions` (kullanıcının yapabildikleri) | YONETICI, MUHASEBE, DEPO, BOLGE_MUDURU (kendi alanı) |
| POST | `/api/v1/transfers` | gövde: `fromWarehouseId`, `toWarehouseId`, `note`, `lines[{productId, quantity}]` | Merkezden şubeye dağıtım → `201` | DEPO (merkez) |
| POST | `/api/v1/transfers/refresh` | — | Önerileri bugünkü stok ve satışla yeniler (TRF-01) | YONETICI, BOLGE_MUDURU |
| POST | `/api/v1/transfers/{id}/approve` · `/reject` | gövde (ret): `reason` | Öneriye karar (TRF-02). Süresi geçince yalnızca yönetici (AKS-02) | BOLGE_MUDURU, YONETICI |
| POST | `/api/v1/transfers/{id}/ship` · `/cancel` | gövde: `vehiclePlate` · `reason` | Sevk irsaliyesini numaralar ve stoktan düşer (TRF-03) · sevkten önce vazgeçer | DEPO (gönderen) |
| POST | `/api/v1/transfers/{id}/receive` | gövde: `lines[{lineId, quantity}]` | Sayılan miktar stoğa girer (BR-31). Gönderen kişi teslim alamaz | DEPO (alan) |
| POST | `/api/v1/transfers/{id}/differences` | gövde: `lineId`, `kind` (`WASTE`\|`COUNT`\|`RETURN`), `note` | Eksik teslimi açıklar | BOLGE_MUDURU, YONETICI |
| GET | `/api/v1/transfers/{id}/pdf` | — | Sevk irsaliyesi PDF'i; sevkten önce `422` | YONETICI, MUHASEBE, DEPO, BOLGE_MUDURU |
| GET / POST | `/api/v1/regions` | gövde: `code`, `name` | Bölgeler | Okuma: tümü · Yazma: YONETICI |
| GET | `/api/v1/regions/users` | — | Depo çalışanı ve bölge müdürlerinin gördüğü yer | YONETICI |
| PUT | `/api/v1/regions/users/{userId}` | gövde: `regionId`, `warehouseId` | Bölge veya şube atar (SUB-01) | YONETICI |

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

**Kurallar:** Satış irsaliyesi yalnızca müşteriye, alış irsaliyesi yalnızca tedarikçiye; pasif cari/ürün/depo kullanılamaz; alış irsaliyesinde tedarikçinin irsaliye numarası zorunlu ve tedarikçi bazında tekil; hizmet kalemleri stok hareketi üretmez; negatif stok `stock.allowNegative` parametresine bağlı (varsayılan kapalı); `purpose` (`SALE`, `SAMPLE`, `CONSIGNMENT`) satış irsaliyesinin amacıdır, numune ve konsinye için fatura beklenmez.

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
| GET | `/api/v1/definitions/company` | — | Geçerli şirket bilgisi. `id`, bilginin sürümüdür | YONETICI, MUHASEBE, SATIS, DEPO |
| PUT | `/api/v1/definitions/company` | Gövde: `id`, `title`, `taxId`, `taxOffice`, `address`, `city` zorunlu; `district`, `phone`, `email`, `webSite`, `eInvoiceAlias`, `tradeRegistryNo`, `mersisNo` | Yeni sürüm ekler, kesilmiş belgeler etkilenmez. `id` geçerli sürüm değilse `409 CONCURRENT_UPDATE` | YONETICI |
| POST | `/api/v1/definitions/units` | Gövde: `code`, `name`, `ublCode` | Birim ekler; kod varsa `409 CONFLICT` | YONETICI |
| PUT | `/api/v1/definitions/units/{id}` | Gövde: `code`, `name`, `ublCode`, `version` | Kullanılmış birimin kodu ve UBL kodu değişmez (`400`) | YONETICI |
| POST | `/api/v1/definitions/units/{id}/deactivate`, `/activate` | — | Birimi pasife alır veya aktifleştirir | YONETICI |
| DELETE | `/api/v1/definitions/units/{id}` | — | Yalnızca hiç kullanılmamış birim silinir, yoksa `422` | YONETICI |
| GET | `/api/v1/definitions/units/{id}/usage` | — | `used`, `activeProductCount`, `draftInvoiceCount` | YONETICI |
| POST | `/api/v1/definitions/vat-rates` | Gövde: `rate` (0-100, 2 ondalık), `name` | Oran ekler; oran varsa `409 CONFLICT` | YONETICI |
| PUT | `/api/v1/definitions/vat-rates/{id}` | Gövde: `rate`, `name`, `version` | Kullanılmış oranın yüzdesi değişmez (`400`) | YONETICI |
| POST | `/api/v1/definitions/vat-rates/{id}/deactivate`, `/activate` | — | Oranı pasife alır veya aktifleştirir | YONETICI |
| DELETE | `/api/v1/definitions/vat-rates/{id}` | — | Yalnızca hiç kullanılmamış oran silinir, yoksa `422` | YONETICI |
| GET | `/api/v1/definitions/vat-rates/{id}/usage` | — | `used`, `activeProductCount`, `draftInvoiceCount` | YONETICI |
| GET | `/api/v1/definitions/currencies` | — | Para birimlerini listeler | YONETICI, MUHASEBE, SATIS, DEPO |
| GET | `/api/v1/definitions/exchange-rates/suggestion` | `currency` (query), `date` (query, belge tarihi) | Belge tarihinden önce açıklanan son TCMB döviz alış kurunu önerir (`currencyCode`, `rateDate`, `rate`). 10 günden eski kur önerilmez; uygun kur yoksa `200` döner ve `data` alanı gelmez | YONETICI, MUHASEBE, SATIS, DEPO |

**Örnek:** `GET /api/v1/definitions/units/1`

```json
{
  "success": true,
  "data": { "id": 1, "code": "ADET", "name": "Adet", "ublCode": "C62", "active": true, "version": 0 },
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
    { "id": 1, "rate": 0.00,  "name": "KDV %0",  "active": true, "version": 0 },
    { "id": 2, "rate": 1.00,  "name": "KDV %1",  "active": true, "version": 0 },
    { "id": 3, "rate": 10.00, "name": "KDV %10", "active": true, "version": 0 },
    { "id": 4, "rate": 20.00, "name": "KDV %20", "active": true, "version": 0 }
  ],
  "requestId": "…",
  "timestamp": "…"
}
```

## Raporlar — `/api/v1/reports` (S9)

Tutarlar TL'dir (belge kuru ile). Taslak, iptal ve reddedilen faturalar dahil edilmez; iadeler eksi yöndedir.
`from` / `to` zorunlu (ISO tarih, en fazla 5 yıl). Her rapor `/export` ile Türkçe Excel uyumlu CSV (UTF-8 BOM, `;`, virgüllü ondalık) verir.

| Metot | Yol | Rol | Açıklama |
|---|---|---|---|
| GET | `/reports/dashboard` | YON, MUH, SAT | Yönetici panosu: bu ay satış/tahsilat, açık/vadesi geçmiş alacak, açık borç, kasa+banka, bekleyen işler, son 6 ay serisi |
| GET | `/reports/sales?from&to&groupBy=party\|product\|month` | YON, MUH, SAT | Satış raporu (adet, matrah, KDV, tevkifat, toplam) |
| GET | `/reports/sales/export` | YON, MUH, SAT | Aynı rapor, CSV |
| GET | `/reports/purchases?from&to&groupBy` | YON, MUH | Alış raporu |
| GET | `/reports/purchases/export` | YON, MUH | CSV |
| GET | `/reports/vat?from&to` | YON, MUH | KDV özeti: oran bazında hesaplanan/indirilecek, tevkifat, ödenecek/devreden |
| GET | `/reports/vat/export` | YON, MUH | CSV |
| GET | `/reports/einvoice-status?from&to` | YON, MUH | e-Fatura/e-Arşiv durum sayıları ve ilgilenilmesi gereken faturalar |
| GET | `/reports/accountant-export?from&to` | YON, MUH | Mali müşavir paketi (ZIP): satış/alış faturaları, tahsilat-ödeme, KDV özeti, cari bakiyeler, OKUBENI |

```json
GET /api/v1/reports/vat?from=2027-01-01&to=2027-01-31
{ "success": true, "data": {
  "rates": [ { "rate": 10, "salesBase": 100.00, "salesVat": 10.00, "purchaseBase": 0.00, "purchaseVat": 0.00 },
             { "rate": 20, "salesBase": 100.00, "salesVat": 20.00, "purchaseBase": 500.00, "purchaseVat": 100.00 } ],
  "salesVat": 30.00, "purchaseVat": 100.00, "salesWithholding": 0.00, "purchaseWithholding": 0.00,
  "netVatPayable": -70.00 } }
```

## Veri geçişi — `/api/v1/migration` (S9)

Türler (`entity`): `PARTY`, `PRODUCT`, `PARTY_OPENING`, `STOCK_OPENING`, `TREASURY_OPENING`.
Akış: şablon → doğrulama (`dryRun=true`, veritabanına yazmaz) → aktarım (`dryRun=false`, ya hep ya hiç) → mutabakat → gerekirse geri alma.
Dosya UTF-8 veya Windows-1254 (Türkçe Excel) olabilir. `1.500` gibi binlik mi ondalık mı belli olmayan sayı satır hatasıdır (`1500` veya `1.500,00` yazılır).
Aynı dosya (SHA-256) ikinci kez aktarılamaz (409); aynı cari/ürün-depo/hesap için ikinci açılış reddedilir.

| Metot | Yol | Rol | Açıklama |
|---|---|---|---|
| GET | `/migration/entities` | YON, MUH | Türler, sütunlar, zorunlu sütunlar, kontrol toplamı tanımı |
| GET | `/migration/templates/{entity}` | YON, MUH | CSV şablonu (başlık + örnek satır) |
| POST | `/migration/{entity}?dryRun=true` | YON, MUH | multipart `file`; doğrulama sonucu ve satır hataları |
| POST | `/migration/{entity}?dryRun=false` | YON | Aktarım; mutabakat tutmazsa geri alınır (status `FAILED`) |
| GET | `/migration/batches` | YON, MUH | Son 100 paket |
| GET | `/migration/batches/{id}` | YON, MUH | Paket ve ilk 200 satır hatası |
| POST | `/migration/batches/{id}/rollback` | YON | Paketi geri al; kayıtlar kullanılıyorsa veya stok/kasa eksiye düşecekse 422 |

```json
POST /api/v1/migration/PARTY?dryRun=true   (file=cari.csv)
{ "success": true, "data": {
  "id": 12, "entity": "PARTY", "status": "FAILED", "dryRun": true, "rowCount": 4, "successCount": 1, "errorCount": 5,
  "controlTotalName": "Satır sayısı", "sourceControlTotal": 4, "targetControlTotal": null,
  "failureMessage": "3 satırda hata var; hiçbir kayıt aktarılmadı. Düzeltip yeniden deneyin.",
  "errors": [ { "rowNo": 3, "field": "vkn_tckn", "message": "Geçerli bir VKN giriniz (10 hane, kontrol hanesi tutmalı)" } ] } }
```

## Parametre Merkezi, Bugün Masası ve e-posta (S12)

| Metot | Yol | Rol | Açıklama |
|---|---|---|---|
| GET | `/parameters?asOf=` | YON, MUH | Parametreler; `asOf` verilirse o günkü değerler (PRM-01, BR-23) |
| GET | `/parameters/{key}/history` | YON, MUH | Değişiklik geçmişi (PRM-02) |
| PUT | `/parameters/{key}` | YON | `{value, validFrom?, note?}`; tür ve aralık denetlenir, geçmiş tarih verilemez |
| GET | `/work-items` | Tümü | Role göre iş listesi; sıra: yasal süre, TL etkisi, bekleme süresi (BGN-01). `dueDate` ekrandaki son tarihtir: yasal süre, yoksa vade veya yanıt süresi. Depoya tutar verilmez |
| GET | `/invoices/{id}/pdf` | MUH, SAT, YON | Fatura PDF görüntüsü (FKS-12) |
| GET | `/parties/{id}/statement/pdf?from=&to=` | MUH, SAT, YON | Ekstre PDF'i |
| POST | `/invoices/{id}/email` | MUH, SAT, YON | `{to, note?}`; faturayı PDF ekiyle sıraya alır, `202` (EPS-01) |
| POST | `/parties/{id}/statement/email?from=&to=` | MUH, SAT, YON | `{to, note?}`; ekstreyi sıraya alır, `202` |
| GET | `/invoices/{id}/emails`, `/parties/{id}/emails` | MUH, SAT, YON | Gönderimler ve sonuçları |
| GET | `/emails?status=&page=&size=`, `/emails/{id}` | MUH, YON | Giden e-postalar; çalışan bildirimlerini yalnızca YON görür |
| PUT | `/emails/{id}` | MUH, YON | Taslağı düzenle `{to, subject, body}` |
| POST | `/emails/{id}/approve` · `/cancel` · `/retry` | MUH, YON | Taslağı onayla · göndermekten vazgeç · hatalıyı yeniden dene |
| POST | `/emails/reminders/prepare?day=` | MUH, YON | Vade hatırlatma taslaklarını şimdi hazırla (normalde her gün 08:00, EPS-02) |
| GET, PUT | `/me/notifications` | Tümü | Kendi bildirim adresim ve aboneliklerim (EPS-03) |
| POST | `/me/notifications/test` · `/summary` | Tümü | Kendime deneme e-postası · bugünün özeti (dakikada bir) |
| POST, DELETE | `/invoices/{id}/dispute` | MUH, YON | İtirazlı işaretle `{note}` / kaldır; itirazlıya hatırlatma gitmez (BR-24) |

**E-posta kuyruğu:** e-posta, işi yapan işlemle aynı transaction'da `email_message` tablosuna yazılır ve 15 saniyede bir çalışan görevle
SMTP üzerinden gönderilir. Posta sunucusu kapalıysa iş durmaz; 1 ve 5 dakika sonra yeniden denenir, üçüncü hatada `FAILED` olur ve
Bugün Masası'na düşer. `event_key` aynı olay için ikinci e-postayı, `FOR UPDATE SKIP LOCKED` iki uygulama kopyasının aynı kaydı almasını engeller.

**Değişen kurallar:** `invoice.selfApprovalLimitTry` üstündeki satış faturasını hazırlayan onaylayamaz, `403` (BR-26) · e-Arşiv iptali alıcıya
iletildikten sonra `invoice.eArchiveCancelDays` günle sınırlı, `422` (BR-17) · ticari fatura yanıt süresi `inbox.commercialResponseDays`
parametresinden okunur (BR-11) · temel e-Faturanın reddi `objectionMethod` (`KEP`, `NOTER`, `TAAHHUTLU_MEKTUP`), `objectionReference` ve
`objectionDate` ister, `400` (BR-25) · DEPO rolüne cari kartta `balance` ve `riskLimit` dönmez (BR-28).

## Maliyet ve Kaçak Radarı (S13)

| Metot | Yol | Rol | Açıklama |
|---|---|---|---|
| GET | `/products/{id}/cost` | MUH, YON | Ağırlıklı ortalama maliyet, son alış fiyatı, stok değeri (MAL-01) |
| GET | `/invoices/{id}/cost-check` | MUH, SAT, YON | Maliyet altı satır uyarısı; SATIS yalnızca uyarıyı görür, tutarları görmez |
| GET | `/reports/margins?from&to&groupBy=invoice\|product\|party` | MUH, YON | Kâr ve marj; maliyeti bilinmeyen satışlar ayrı sütunda |
| GET | `/radar/summary` | MUH, YON | Sınıf toplamları (kayıp, risk, bağlı para ayrı), son tarama, yanlış alarm oranı, aylık kazanım |
| GET | `/radar/findings?status&rule&category&includeMinor&page&size` | MUH, YON | Bulgular; `status` yoksa açık ve incelenenler, TL etkisine göre |
| GET | `/radar/findings/{id}` | MUH, YON | Bulgu, kanıt belgesi ve önerilen adım |
| POST | `/radar/scan` | MUH, YON | Taramayı şimdi çalıştırır |
| POST | `/radar/findings/{id}/take` · `/resolve` · `/false-alarm` | MUH, YON | İncelemeye al · çözüldü (not ve kazanılan tutar) · yanlış alarm `{reason}` |
| POST | `/radar/findings/{id}/false-alarm/decision?approved=` | MUH, YON | Yüksek tutarlı yanlış alarm için ikinci kişinin kararı |
| POST | `/radar/findings/{id}/invoice-draft` | MUH | Faturalanmamış irsaliyeden fatura taslağı, `201` (RAD-10) |
| PUT | `/payments/{id}/advance?value=` | MUH, YON | Tahsilatı avans olarak işaretler; KR-07 uyarmaz |

**Kurallar:** KR-01, 02, 03, 04, 06, 07, 08, 10 ve 11. KR-05 satın alma siparişini, KR-09 iskonto onayını gerektirdiği için yok.
KR-10'un iptal süresi bölümü yalnızca itirazlı e-Arşiv faturalarına bakar. Tarama her gece 03:00'te ve belge onaylarından
kısa süre sonra çalışır. Eşikler `radar.*` parametrelerindedir.

## Sistem

Hata bildirimi, dışa aktarma, PDF, rapor ve arama uçlarında kullanıcı başına istek sınırı vardır. Aşılınca 429 `TOO_MANY_REQUESTS` ve `Retry-After` döner (S33).

| Metot | Endpoint | Açıklama |
|---|---|---|
| POST | `/api/v1/client-errors` | Web'de çöken sayfayı loglar `{message, path, component?}`; `traceId` döner. Giriş yapmış herkes (S22) |
| GET | `/actuator/health` | Uygulama ve veritabanı sağlık durumu (`{"status":"UP"}`) |
| GET | `/actuator/health/liveness`, `/actuator/health/readiness` | Container probları |
| GET | `/actuator/health/external` | SMTP, IMAP ve entegratör durumu, nedeniyle. Yalnızca YONETICI; biri ulaşılamıyorsa 503 (S33) |
| GET | `/api-docs` | OpenAPI 3 JSON |
| GET | `/swagger-ui` | Etkileşimli API belgesi |

## "Neden bu rakam?" (S24)

| Metot | Adres | Parametre | Açıklama | Roller |
|---|---|---|---|---|
| GET | `/api/v1/trace/parties/{id}/balance` | — | Cari bakiyeyi oluşturan hareketler | MUHASEBE, YONETICI, SATIS (yalnızca müşteri) |
| GET | `/api/v1/trace/products/{id}/stock` | `warehouseId` | Stok miktarını oluşturan hareketler | Stok görebilen roller, kendi depolarıyla |
| GET | `/api/v1/trace/products/{id}/cost` | — | Ortalama maliyetin adım adım oluşması | MUHASEBE, YONETICI |
| GET | `/api/v1/trace/margins/{groupBy}/{id}` | `from`, `to` | Kârı oluşturan satış satırları (`product`, `party`, `invoice`) | MUHASEBE, YONETICI |

Yanıtta `displayed` ekrandaki rakam, `total` hareketlerden hesaplanan rakam, `matches` ikisinin eşitliğidir. Kullanıcının açamayacağı belge `restricted: true` ile ve numarasız döner.

## Kur farkı (S25)

| Metot | Adres | Gövde | Açıklama | Roller |
|---|---|---|---|---|
| POST | `/api/v1/payments/{id}/exchange-differences/{differenceId}/decision` | `{invoiceNeeded, note?}` | Kur farkı faturası gerekip gerekmediği (BR-27). `invoiceNeeded: false` ise `note` zorunlu, `400`. Karar verilmişse `422` | MUHASEBE |

`GET /api/v1/payments/{id}` yanıtına `exchangeDifferences` eklendi. `differenceTry` artıysa fark lehimize, eksiyse aleyhimizedir.
