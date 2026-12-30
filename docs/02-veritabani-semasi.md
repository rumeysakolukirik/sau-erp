# Veritabanı Şeması

> Sürüm 0.1 · 13 Aralık 2026 · PostgreSQL 16 · Flyway
>
> Kaynak: [`backend/src/main/resources/db/migration/V1__init_schema.sql`](../backend/src/main/resources/db/migration/V1__init_schema.sql)

## 1. Tasarım İlkeleri

| İlke | Uygulama |
|---|---|
| Adlandırma | Tablo ve kolonlar İngilizce `snake_case`; JPA entity'leri `PascalCase` (örn. `party_transaction` → `PartyTransaction`) |
| Anahtar | Tüm tablolarda `BIGINT GENERATED ALWAYS AS IDENTITY` birincil anahtar |
| Enum | `VARCHAR` + `CHECK` kısıtı → JPA'da `@Enumerated(EnumType.STRING)` |
| Sayısal hassasiyet | Tutar `NUMERIC(18,2)`, miktar ve birim fiyat `NUMERIC(18,4)`, kur `NUMERIC(18,6)`; Java'da `BigDecimal` |
| Denetim | `created_at/by`, `updated_at/by`; kritik işlemler ayrıca `audit_log` (JSONB eski/yeni değer + trace ID) |
| Eşzamanlılık | `version` kolonu → JPA `@Version` (optimistik kilit); numara serisi ve kapama için `SELECT … FOR UPDATE` |
| Değişmez defterler | `party_transaction`, `stock_movement`, `treasury_movement` satırları silinmez/güncellenmez; düzeltme `reversal_of_id` ile ters kayıt |
| Bakiyeler | Saklanmaz, hareketlerden hesaplanır (`v_party_balance`, `v_stock_balance`, `v_invoice_open_amount`). Performans gerekirse ileride özet tablo eklenir |
| Belgede kopya | Fatura satırına KDV oranı, birim fiyat vb. belge anındaki değer kopyalanır; tanım tabloları değişse de geçmiş belge değişmez |
| Normalizasyon | 3NF; bilinçli istisnalar: belge üzerindeki toplam alanları (`invoice.payable_amount` vb.) ve hareketlerdeki TL karşılıkları — yasal belge olarak dondurulmuş değerler oldukları için |

## 2. Alan (Domain) Haritası

| Alan | Tablolar |
|---|---|
| Ortak tanımlar | `app_user`, `company`, `currency`, `exchange_rate`, `unit`, `vat_rate`, `invoice_series`, `app_parameter`, `attachment` |
| Cari | `party`, `party_address`, `party_contact`, `party_transaction`, `reconciliation` |
| Stok | `region`, `product`, `warehouse`, `stock_lot`, `stock_movement`, `despatch`, `despatch_line` |
| Fatura | `invoice`, `invoice_line`, `invoice_despatch`, `invoice_status_history`, `einvoice_submission` |
| Fatura kabul | `inbox_document`, `inbox_document_line`, `inbox_check_result` |
| Finans | `treasury_account`, `treasury_movement`, `payment`, `payment_allocation`, `cheque`, `cheque_movement` |
| Geçiş ve denetim | `migration_batch`, `migration_error`, `audit_log` |

Toplam **36 tablo, 3 view**.

## 3. ER Diyagramları

Okunabilirlik için diyagram alanlara bölünmüştür. Denetim kolonları (`created_*`, `updated_*`, `version`) diyagramlarda gösterilmemiştir.

### 3.1 Genel Bakış

```mermaid
erDiagram
    PARTY ||--o{ INVOICE : "fatura"
    PARTY ||--o{ PARTY_TRANSACTION : "cari hareket"
    PARTY ||--o{ PAYMENT : "tahsilat/ödeme"
    PARTY ||--o{ DESPATCH : "irsaliye"
    PARTY ||--o{ CHEQUE : "çek/senet"
    PARTY ||--o{ INBOX_DOCUMENT : "gönderen"
    INVOICE ||--|{ INVOICE_LINE : "satır"
    INVOICE ||--o{ PAYMENT_ALLOCATION : "kapama"
    PAYMENT ||--o{ PAYMENT_ALLOCATION : "kapama"
    INVOICE ||--o{ PARTY_TRANSACTION : "üretir"
    PAYMENT ||--o{ PARTY_TRANSACTION : "üretir"
    PAYMENT ||--o{ TREASURY_MOVEMENT : "üretir"
    INVOICE_LINE ||--o{ STOCK_MOVEMENT : "üretir"
    DESPATCH ||--|{ DESPATCH_LINE : "satır"
    DESPATCH_LINE ||--o{ STOCK_MOVEMENT : "üretir"
    PRODUCT ||--o{ STOCK_MOVEMENT : ""
    WAREHOUSE ||--o{ STOCK_MOVEMENT : ""
    INBOX_DOCUMENT |o--o| INVOICE : "alış faturasına aktarılır"
    TREASURY_ACCOUNT ||--o{ TREASURY_MOVEMENT : ""
```

### 3.2 Cari ve Ortak Tanımlar

```mermaid
erDiagram
    PARTY {
        bigint id PK
        varchar code UK
        varchar party_role "CUSTOMER|SUPPLIER|BOTH"
        varchar legal_type "CORPORATE|INDIVIDUAL"
        varchar title
        varchar first_name
        varchar last_name
        varchar tax_id UK "VKN 10 / TCKN 11"
        varchar tax_office
        char currency_code FK
        smallint payment_term_days
        numeric risk_limit
        boolean e_invoice_registered
        varchar e_invoice_alias
        boolean is_active
    }
    PARTY_ADDRESS {
        bigint id PK
        bigint party_id FK
        varchar address_type "BILLING|SHIPPING"
        varchar address_line
        varchar city
        boolean is_default
    }
    PARTY_CONTACT {
        bigint id PK
        bigint party_id FK
        varchar full_name
        varchar phone
        varchar email
    }
    PARTY_TRANSACTION {
        bigint id PK
        bigint party_id FK
        date txn_date
        date due_date
        varchar source_type
        bigint invoice_id FK
        bigint payment_id FK
        bigint cheque_id FK
        numeric debit
        numeric credit
        char currency_code FK
        numeric exchange_rate
        numeric debit_try
        numeric credit_try
        bigint reversal_of_id FK
    }
    RECONCILIATION {
        bigint id PK
        bigint party_id FK
        date period_end
        numeric balance
        varchar status "DRAFT|SENT|CONFIRMED|DISPUTED"
        numeric counterparty_balance
    }
    CURRENCY {
        char code PK
        varchar name
    }
    EXCHANGE_RATE {
        bigint id PK
        char currency_code FK
        date rate_date
        numeric buying_rate
        numeric selling_rate
    }
    PARTY ||--o{ PARTY_ADDRESS : ""
    PARTY ||--o{ PARTY_CONTACT : ""
    PARTY ||--o{ PARTY_TRANSACTION : ""
    PARTY ||--o{ RECONCILIATION : ""
    CURRENCY ||--o{ PARTY : ""
    CURRENCY ||--o{ EXCHANGE_RATE : ""
    PARTY_TRANSACTION |o--o| PARTY_TRANSACTION : "ters kayıt"
```

### 3.3 Stok ve İrsaliye

```mermaid
erDiagram
    PRODUCT {
        bigint id PK
        varchar code UK
        varchar name
        varchar product_type "GOODS|SERVICE"
        bigint unit_id FK
        bigint vat_rate_id FK
        varchar barcode UK
        numeric purchase_price
        numeric sales_price
        boolean track_stock
        numeric min_stock
    }
    UNIT {
        bigint id PK
        varchar code UK
        varchar ubl_code
    }
    VAT_RATE {
        bigint id PK
        numeric rate UK
    }
    WAREHOUSE {
        bigint id PK
        varchar code UK
        varchar name
    }
    STOCK_MOVEMENT {
        bigint id PK
        bigint product_id FK
        bigint warehouse_id FK
        date movement_date
        varchar movement_type
        numeric quantity "giriş +, çıkış -"
        numeric unit_cost
        bigint despatch_line_id FK
        bigint invoice_line_id FK
        uuid transfer_group
        bigint reversal_of_id FK
    }
    DESPATCH {
        bigint id PK
        varchar despatch_no
        varchar direction "OUT|IN"
        bigint party_id FK
        bigint warehouse_id FK
        date despatch_date
        varchar status
    }
    DESPATCH_LINE {
        bigint id PK
        bigint despatch_id FK
        bigint product_id FK
        numeric quantity
        numeric invoiced_quantity
    }
    UNIT ||--o{ PRODUCT : ""
    VAT_RATE ||--o{ PRODUCT : ""
    PRODUCT ||--o{ STOCK_MOVEMENT : ""
    WAREHOUSE ||--o{ STOCK_MOVEMENT : ""
    WAREHOUSE ||--o{ DESPATCH : ""
    DESPATCH ||--|{ DESPATCH_LINE : ""
    PRODUCT ||--o{ DESPATCH_LINE : ""
    DESPATCH_LINE ||--o{ STOCK_MOVEMENT : ""
```

### 3.4 Fatura ve e-Fatura Gönderimi

```mermaid
erDiagram
    INVOICE {
        bigint id PK
        varchar direction "SALES|PURCHASE"
        varchar invoice_no "ABC2027000000001"
        uuid ettn UK
        bigint series_id FK
        varchar document_kind "E_INVOICE|E_ARCHIVE|PAPER"
        varchar profile "TEMELFATURA|TICARIFATURA|EARSIVFATURA"
        varchar invoice_type "SATIS|IADE|TEVKIFAT|ISTISNA"
        bigint party_id FK
        bigint warehouse_id FK
        date issue_date
        date due_date
        char currency_code FK
        numeric exchange_rate
        numeric line_extension_amount
        numeric discount_total
        numeric tax_exclusive_amount
        numeric vat_total
        numeric withholding_total
        numeric payable_amount
        varchar status
        bigint original_invoice_id FK "iade için"
        bigint inbox_document_id FK
    }
    INVOICE_LINE {
        bigint id PK
        bigint invoice_id FK
        smallint line_no
        bigint product_id FK
        varchar description
        numeric quantity
        bigint unit_id FK
        numeric unit_price
        numeric discount_amount
        numeric line_amount
        numeric vat_rate
        numeric vat_amount
        varchar withholding_code
        numeric withholding_amount
        bigint despatch_line_id FK
    }
    INVOICE_SERIES {
        bigint id PK
        char prefix
        varchar document_kind
        smallint year
        bigint last_number
    }
    INVOICE_STATUS_HISTORY {
        bigint id PK
        bigint invoice_id FK
        varchar from_status
        varchar to_status
        timestamptz changed_at
    }
    EINVOICE_SUBMISSION {
        bigint id PK
        bigint invoice_id FK
        smallint attempt_no
        uuid envelope_id
        text request_xml
        varchar response_code
        varchar status "PENDING|SUCCESS|FAILED"
        varchar trace_id
    }
    INVOICE_DESPATCH {
        bigint invoice_id PK,FK
        bigint despatch_id PK,FK
    }
    INVOICE ||--|{ INVOICE_LINE : ""
    INVOICE_SERIES ||--o{ INVOICE : "numara verir"
    INVOICE ||--o{ INVOICE_STATUS_HISTORY : ""
    INVOICE ||--o{ EINVOICE_SUBMISSION : ""
    INVOICE ||--o{ INVOICE_DESPATCH : ""
    INVOICE |o--o{ INVOICE : "iade"
```

### 3.5 Fatura Kabul (Gelen Kutusu)

```mermaid
erDiagram
    INBOX_DOCUMENT {
        bigint id PK
        varchar source "E_INVOICE|EMAIL|PAPER"
        timestamptz received_at
        varchar sender_tax_id
        bigint party_id FK
        varchar invoice_no
        uuid ettn UK
        varchar profile
        date issue_date
        numeric payable_amount
        text raw_xml
        bigint attachment_id FK
        varchar status
        date response_deadline
        varchar reject_reason
        bigint assigned_to FK
        varchar process_instance_id "jBPM süreç kimliği (UUID)"
        bigint purchase_invoice_id FK
    }
    INBOX_DOCUMENT_LINE {
        bigint id PK
        bigint inbox_document_id FK
        varchar description
        numeric quantity
        numeric unit_price
        numeric vat_rate
        bigint matched_product_id FK
    }
    INBOX_CHECK_RESULT {
        bigint id PK
        bigint inbox_document_id FK
        varchar check_code
        varchar result "PASS|WARN|FAIL"
        varchar message
    }
    ATTACHMENT {
        bigint id PK
        varchar file_name
        varchar content_type
        char sha256
        varchar storage_path
    }
    INBOX_DOCUMENT ||--|{ INBOX_DOCUMENT_LINE : ""
    INBOX_DOCUMENT ||--o{ INBOX_CHECK_RESULT : ""
    ATTACHMENT |o--o{ INBOX_DOCUMENT : ""
```

**E-postayla gelen ekler (V11):** `inbox_mail` alınan her e-postayı (tekil `message_key`), `inbox_mail_file` her eki ve sonucunu tutar (`IMPORTED`, `WAITING`, `QUARANTINED`, `DUPLICATE`, `REJECTED`, `DISMISSED`); kutuya alınan ek `inbox_document_id` ile belgeye bağlanır. `inbox_mail_state` tek satırdır: son okuma zamanı ve hatası.

**Onay süreci (V10):** `process_step` her adımın kişisini ve zamanını tutar. `process_instances`, `correlation_instances`, `business_key_mapping` ve `event_types` jBPM'in kendi tablolarıdır; uygulama kodu bunlara yazmaz.

### 3.6 Finans

```mermaid
erDiagram
    TREASURY_ACCOUNT {
        bigint id PK
        varchar code UK
        varchar account_type "CASH|BANK"
        char currency_code FK
        varchar bank_name
        varchar iban UK
    }
    TREASURY_MOVEMENT {
        bigint id PK
        bigint treasury_account_id FK
        date movement_date
        varchar movement_type
        numeric amount_in
        numeric amount_out
        bigint payment_id FK
        bigint cheque_id FK
        uuid transfer_group
    }
    PAYMENT {
        bigint id PK
        varchar payment_no UK
        varchar direction "COLLECTION|PAYMENT"
        varchar method
        bigint party_id FK
        bigint treasury_account_id FK
        bigint cheque_id FK
        date payment_date
        numeric amount
        varchar status
    }
    PAYMENT_ALLOCATION {
        bigint id PK
        bigint payment_id FK
        bigint invoice_id FK
        numeric amount
    }
    CHEQUE {
        bigint id PK
        varchar kind "CHEQUE|PROMISSORY_NOTE"
        varchar direction "RECEIVED|ISSUED"
        varchar serial_no
        bigint party_id FK
        date due_date
        numeric amount
        varchar status
        bigint current_holder_party_id FK
    }
    CHEQUE_MOVEMENT {
        bigint id PK
        bigint cheque_id FK
        varchar from_status
        varchar to_status
        date movement_date
    }
    TREASURY_ACCOUNT ||--o{ TREASURY_MOVEMENT : ""
    TREASURY_ACCOUNT ||--o{ PAYMENT : ""
    PAYMENT ||--o{ PAYMENT_ALLOCATION : ""
    PAYMENT ||--o{ TREASURY_MOVEMENT : ""
    CHEQUE |o--o{ PAYMENT : ""
    CHEQUE ||--o{ CHEQUE_MOVEMENT : ""
    CHEQUE |o--o{ TREASURY_MOVEMENT : ""
```

## 4. Belge → Hareket Eşlemesi

Her iş belgesi onaylandığında aynı veritabanı transaction'ı içinde aşağıdaki hareketler üretilir:

| Belge / olay | `party_transaction` | `stock_movement` | `treasury_movement` |
|---|---|---|---|
| Satış faturası onayı | Borç (debit) = `payable_amount` | Satır başına çıkış (−), irsaliyesi olmayan ve stok takipli satırlar için | — |
| Alış faturası kaydı (gelen kutusundan) | Alacak (credit) | Giriş (+) | — |
| Satış iadesi | Alacak | Giriş (+) | — |
| Satış irsaliyesi onayı | — | Çıkış (−) | — |
| Tahsilat (nakit/havale/kart) | Alacak | — | Giriş (`amount_in`) |
| Tahsilat (çek/senet) | Alacak | — | — (çek portföye girer, bankada tahsil edilince `CHEQUE_COLLECT`) |
| Ödeme | Borç | — | Çıkış (`amount_out`) |
| Fatura iptali / ticari fatura reddi | Ters kayıt (`REVERSAL`) | Ters kayıt | — |
| Virman | — | — | İki satır, aynı `transfer_group` |
| Depolar arası transfer | — | `TRANSFER_OUT` (−) + `TRANSFER_IN` (+), aynı `transfer_group` | — |

## 5. Bütünlük Kısıtları (Özet)

| Kısıt | Nerede | İlgili kural |
|---|---|---|
| VKN 10 / TCKN 11 hane, kişi türüne göre unvan veya ad-soyad zorunlu | `party.ck_party_tax_id` | BR-01 |
| VKN/TCKN benzersiz (nihai tüketici `11111111111` hariç) | `ux_party_tax_id` (kısmi indeks) | BR-01 |
| Satış fatura no ve ETTN benzersiz | `ux_invoice_sales_no`, `ux_invoice_ettn` | BR-03 |
| Aynı tedarikçiden aynı fatura no tekrar kaydedilemez | `ux_invoice_purchase_no`, `ux_inbox_ettn` | BR-12 |
| Taslak dışındaki faturanın numarası olmalı | `ck_invoice_numbered` | BR-03 |
| Satış iadesi orijinal faturaya bağlı olmalı | `ck_invoice_return` | FKS-09 |
| Hizmet ürünleri stok takip edilmez | `ck_product_service_no_stock` | STK-04 |
| Hareket satırı ya borç ya alacak (ikisi birden değil) | `party_transaction`, `treasury_movement` CHECK | BR-09 |
| Ret edilen gelen belgede gerekçe zorunlu | `ck_inbox_reject_reason` | FKB-07 |
| Çek/senetle ödemede çek kaydı, diğerlerinde kasa/banka zorunlu | `ck_payment_source` | FIN-02 |
| Faturalanan miktar irsaliye miktarını aşamaz | `despatch_line` CHECK | STK-06 |

Uygulama katmanında kontrol edilenler: VKN/TCKN algoritması, kapama toplamının fatura tutarını aşmaması (BR-10, satır kilidiyle), negatif stok (BR-14), fatura tarih sırası (BR-04), risk limiti (BR-16).

## 6. Sonraki Migration'lar (planlanan)

| Sürüm | İçerik | Sprint |
|---|---|---|
| `V2__stock_sequences.sql` ✅ | Satış irsaliyesi numara sayacı (`despatch_out_no_seq`), stok toplama indeksi | S4 |
| `V3__invoice.sql` ✅ | İade satırı → satış satırı bağı (`invoice_line.original_line_id`), şirket bilgisi, fatura seri önekleri | S5 |
| `V4__inbox.sql` ✅ | Gelen kutusu indeksleri, yönetici onayı isteği kolonları, kontrol parametreleri | S6 |
| `V5__finance.sql` ✅ | Tahsilat/ödeme numara sayaçları, çek seri tekilliği, finans indeksleri, mutabakat yanıtlayan | S7 |
| `V6__data_migration.sql` ✅ | Veri geçişi: `party`, `product`, `treasury_movement` tablolarına `migration_batch_id` (geri alma için), paket hata mesajı ve geri alma bilgisi. Demo verisi SQL yerine `demo-data/` CSV'leri ile veri geçişi ekranından yüklenir | S9 |
| `V7__indexes_reporting.sql` | Rapor sorguları için ek indeksler (ölçümden sonra) | S9 |
| `V8__balance_snapshots.sql` | Gerekirse dönem sonu bakiye özet tabloları | S9 |

## Şube, bölge ve parti (V12)

| Tablo / sütun | Ne tutar |
|---|---|
| `region` | Şubelerin bağlı olduğu bölge |
| `warehouse.kind`, `region_id` | Merkez deposu (`CENTRAL`) veya şube (`BRANCH`). Şubede bölge zorunludur (CHECK) |
| `app_user.region_id`, `warehouse_id` | Bölge müdürünün bölgesi, şube çalışanının şubesi. Rol Keycloak'tan, alan buradan gelir |
| `product.expiry_kind`, `expiry_warn_days` | Doluysa ürün partiyle izlenir: `STT` veya `TETT`. Boşsa ürün eskisi gibi çalışır |
| `stock_lot` | Parti no, tarih, tarih türü ve TETT için yönetici kararı. `(product_id, lot_no)` tekildir |
| `stock_movement.lot_id`, `lot_reason` | Hareketin partisi ve en yakın tarihli parti atlandıysa gerekçesi. Partinin miktarı bu hareketlerin toplamıdır |
| `stock_movement.movement_type = 'WASTE'` | Fire (imha) |
| `despatch_line.lot_no`, `expiry_date`, `lot_id`, `lot_reason` | Alışta gelen parti, satışta seçilen parti |

Partinin miktarı ayrı bir sütunda tutulmaz; hareketlerden toplanır. Böylece stok toplamı ile parti toplamı birbirinden ayrılamaz.

## Gün sonu satışı ve transfer (V13)

| Tablo / sütun | Ne tutar |
|---|---|
| `branch_sales_file` | İşlenen dosya. `sha256` tekildir: aynı dosya ikinci kez işlenmez (SUB-02) |
| `branch_sale` | Şube, gün, ürün, miktar ve tutar. `(warehouse_id, sale_date, product_id)` tekildir |
| `branch_transfer` | Transfer belgesi: öneri (`PROPOSAL`) veya merkezden dağıtım (`MANUAL`), durum, sevk irsaliyesi no, önerinin hesabı, jBPM süreç kimliği |
| `branch_transfer_line` | Ürün, parti, gönderilen ve teslim alınan miktar, farkın açıklaması |
| `stock_movement.transfer_group` | Transferin çıkış ve giriş hareketlerini bağlar (`branch_transfer.movement_group`) |

Kuralların bir kısmı veritabanında da durur: irsaliye numarası olmadan `SHIPPED` olunamaz, teslim alınan miktar gönderileni aşamaz, açıklamasız fark kapanamaz. Yoldaki mal ayrı bir depoda tutulmaz; çıkış yazılmış, giriş henüz yazılmamıştır.

## Tekrarlanan istekler (V16)

| Tablo / sütun | Ne tutar |
|---|---|
| `idempotency_key.idempotency_key` | İstemcinin ürettiği anahtar. Tekildir |
| `operation`, `request_hash` | Metot ve uç nokta, istek gövdesinin SHA-256 özeti. Aynı anahtarın farklı bilgiyle kullanıldığını yakalar |
| `response_status`, `resource_id` | İlk yanıtın kodu ve oluşan kaydın kimliği. Yanıt gövdesi saklanmaz, kayıttan yeniden okunur |
| `created_by`, `created_at` | Kaydeden kullanıcı ve zaman |

Satır, oluşan kayıtla aynı transaction'da yazılır. Kayıt geri alınırsa anahtar da serbest kalır.

`resource_id`, `operation` sütununa göre farklı tabloyu gösterir: tahsilat/ödemede `payment`, virmanda çıkış hareketi (`treasury_movement`), elle cari harekette `party_transaction`, stok girişinde `stock_movement`. Bu yüzden yabancı anahtar değildir.

## Çek serisinin tekilliği (V17)

Alınan çekte tür, banka ve seri numarası birlikte tekildir. İade edilmiş ya da fişi iptal edilmiş çek (`RETURNED`) bu kuralın dışındadır; böylece yanlış girilen çek düzeltilip yeniden girilebilir.

## Kabul/ret yanıtı kuyruğu (V18)

| Tablo / sütun | Ne tutar |
|---|---|
| `inbox_response.inbox_document_id` | Yanıtın ait olduğu gelen fatura. Tekildir: bir faturaya tek yanıt verilir |
| `ettn`, `accepted`, `reason` | Entegratöre gidecek bilgi |
| `status` | `PENDING` gönderilecek veya yeniden denenecek, `SENT` iletildi, `FAILED` geri çevrildi |
| `attempts`, `next_attempt_at` | Kaçıncı deneme ve sıradaki denemenin zamanı |
| `response_code`, `response_message`, `sent_at` | Entegratörün cevabı ve iletildiği an |

Satır, kararla aynı transaction'da yazılır. `mock_integrator_response` sahte entegratörün kendi defteridir; ERP kodu okumaz.

## Zamanlanmış görev kilitleri (V19)

`shedlock` tablosunda her zamanlanmış görev için bir satır vardır: `name` (görev), `lock_until` (kilidin bitişi), `locked_at` ve `locked_by` (son çalıştıran kopya). Zamanlar UTC'dir ve veritabanının saatiyle yazılır. Satırlar silinmez, her çalışmada güncellenir. Tablo iş verisi tutmaz.

## Tanımlar (V20)

**Şirket bilgisi sürümlüdür (TAN-01).** `company` satırı güncellenmez; her değişiklik yeni satırdır ve geçerli bilgi en son satırdır. `replaces_id` hangi satırın yerine geçtiğini tutar ve tekildir (`uq_company_replaces`): aynı anda yapılan iki değişiklikten yalnızca biri yazılır.

| Kolon | Ne zaman dolar | Kısıt |
|---|---|---|
| `invoice.company_id` | Satış faturası onaylanınca | `ck_invoice_company`: ETTN'si olan satış faturasında boş olamaz |
| `branch_transfer.company_id` | Transfer sevk edilince | `ck_transfer_company`: numarası olan transferde boş olamaz |

V20 çalışırken var olan belgeler o günkü şirket satırına bağlanır. Alış faturasında kolon boştur, çünkü belgeyi tedarikçi düzenler.

**Birim ve KDV oranı (TAN-02, TAN-03).** `unit.is_active` ve iki tabloya `version` eklendi. Kullanılmış tanım silinmez. `invoice_line.vat_rate` oranı değer olarak taşır ve `vat_rate` tablosuna bağlı değildir; bu yüzden bir oranın kullanılıp kullanılmadığına satırdaki değerle de bakılır.

## Döviz kuru (S31)

`exchange_rate` tablosu V1'den beri vardı, S31 ile kullanılmaya başlandı; yeni migration gerekmedi. `UNIQUE (currency_code, rate_date)` sayesinde aynı günün kuru bir kez durur: kayıt `ON CONFLICT DO NOTHING` ile yapılır, uygulamanın iki kopyası aynı anda çalışsa da ikinci satır oluşmaz. `rate_date`, TCMB'nin kuru açıkladığı gündür. Belgeler bu tabloya bağlı değildir; her belge kendi `exchange_rate` değerini saklar, böylece eski belgenin kuru sonradan değişmez.
