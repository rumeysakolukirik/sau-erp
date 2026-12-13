-- =====================================================================
-- ERP — V1 başlangıç şeması (PostgreSQL 16)
-- Kurallar:
--   * Tablo/kolon adları İngilizce snake_case (JPA entity eşlemesi için)
--   * Enum değerleri VARCHAR + CHECK (JPA @Enumerated(EnumType.STRING))
--   * Tutarlar NUMERIC(18,2), miktarlar NUMERIC(18,4), kurlar NUMERIC(18,6)
--   * Her ana tabloda denetim kolonları + optimistik kilit (version)
--   * Hareket tabloları (party_transaction, stock_movement, treasury_movement)
--     silinmez; düzeltme ters kayıtla yapılır
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. ORTAK TANIMLAR
-- ---------------------------------------------------------------------

CREATE TABLE app_user (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    keycloak_id     UUID         NOT NULL UNIQUE,
    username        VARCHAR(100) NOT NULL UNIQUE,
    full_name       VARCHAR(200) NOT NULL,
    email           VARCHAR(200),
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    last_login_at   TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE app_user IS 'Keycloak kullanıcılarının yerel gölge kaydı (denetim ve atama için). Şifre/rol burada tutulmaz.';

CREATE TABLE company (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title               VARCHAR(250) NOT NULL,
    tax_id              VARCHAR(11)  NOT NULL,
    tax_office          VARCHAR(100) NOT NULL,
    address             VARCHAR(500) NOT NULL,
    city                VARCHAR(100) NOT NULL,
    district            VARCHAR(100),
    phone               VARCHAR(30),
    email               VARCHAR(200),
    web_site            VARCHAR(200),
    e_invoice_alias     VARCHAR(200),
    trade_registry_no   VARCHAR(50),
    mersis_no           VARCHAR(16),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version             INTEGER      NOT NULL DEFAULT 0
);
COMMENT ON TABLE company IS 'Faturayı düzenleyen şirketin bilgileri (tek satır).';

CREATE TABLE currency (
    code        CHAR(3)      PRIMARY KEY,
    name        VARCHAR(50)  NOT NULL,
    symbol      VARCHAR(5)
);

CREATE TABLE exchange_rate (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    currency_code   CHAR(3)       NOT NULL REFERENCES currency(code),
    rate_date       DATE          NOT NULL,
    buying_rate     NUMERIC(18,6) NOT NULL CHECK (buying_rate > 0),
    selling_rate    NUMERIC(18,6) NOT NULL CHECK (selling_rate > 0),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (currency_code, rate_date)
);

CREATE TABLE unit (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        VARCHAR(10)  NOT NULL UNIQUE,
    name        VARCHAR(50)  NOT NULL,
    ubl_code    VARCHAR(5)   NOT NULL
);
COMMENT ON COLUMN unit.ubl_code IS 'UBL-TR birim kodu (C62=Adet, KGM=Kg, LTR=Litre, HUR=Saat ...)';

CREATE TABLE vat_rate (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    rate        NUMERIC(5,2) NOT NULL UNIQUE CHECK (rate >= 0 AND rate <= 100),
    name        VARCHAR(50)  NOT NULL,
    is_active   BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE invoice_series (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    prefix          CHAR(3)     NOT NULL CHECK (prefix ~ '^[A-Z0-9]{3}$'),
    document_kind   VARCHAR(20) NOT NULL CHECK (document_kind IN ('E_INVOICE','E_ARCHIVE','PAPER')),
    year            SMALLINT    NOT NULL,
    last_number     BIGINT      NOT NULL DEFAULT 0 CHECK (last_number >= 0),
    last_issue_date DATE,
    is_default      BOOLEAN     NOT NULL DEFAULT FALSE,
    version         INTEGER     NOT NULL DEFAULT 0,
    UNIQUE (prefix, year)
);
COMMENT ON TABLE invoice_series IS 'Fatura no = prefix + year + 9 hane sıra (BR-03). Numara alınırken satır SELECT ... FOR UPDATE ile kilitlenir.';

CREATE TABLE app_parameter (
    key         VARCHAR(100) PRIMARY KEY,
    value       VARCHAR(500) NOT NULL,
    description VARCHAR(300),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by  BIGINT REFERENCES app_user(id)
);

CREATE TABLE attachment (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    file_name       VARCHAR(255) NOT NULL,
    content_type    VARCHAR(100) NOT NULL,
    size_bytes      BIGINT       NOT NULL CHECK (size_bytes >= 0),
    sha256          CHAR(64)     NOT NULL,
    storage_path    VARCHAR(500) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by      BIGINT REFERENCES app_user(id)
);

-- ---------------------------------------------------------------------
-- 2. CARİ
-- ---------------------------------------------------------------------

CREATE TABLE party (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                    VARCHAR(30)   NOT NULL UNIQUE,
    party_role              VARCHAR(10)   NOT NULL CHECK (party_role IN ('CUSTOMER','SUPPLIER','BOTH')),
    legal_type              VARCHAR(10)   NOT NULL CHECK (legal_type IN ('CORPORATE','INDIVIDUAL')),
    title                   VARCHAR(250),
    first_name              VARCHAR(100),
    last_name               VARCHAR(100),
    tax_id                  VARCHAR(11)   NOT NULL,
    tax_office              VARCHAR(100),
    currency_code           CHAR(3)       NOT NULL DEFAULT 'TRY' REFERENCES currency(code),
    payment_term_days       SMALLINT      NOT NULL DEFAULT 0 CHECK (payment_term_days >= 0),
    risk_limit              NUMERIC(18,2) CHECK (risk_limit >= 0),
    e_invoice_registered    BOOLEAN       NOT NULL DEFAULT FALSE,
    e_invoice_alias         VARCHAR(200),
    e_invoice_checked_at    TIMESTAMPTZ,
    email                   VARCHAR(200),
    phone                   VARCHAR(30),
    notes                   TEXT,
    is_active               BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by              BIGINT REFERENCES app_user(id),
    updated_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by              BIGINT REFERENCES app_user(id),
    version                 INTEGER       NOT NULL DEFAULT 0,
    CONSTRAINT ck_party_tax_id CHECK (
        (legal_type = 'CORPORATE'  AND tax_id ~ '^[0-9]{10}$' AND title IS NOT NULL) OR
        (legal_type = 'INDIVIDUAL' AND tax_id ~ '^[0-9]{11}$' AND first_name IS NOT NULL AND last_name IS NOT NULL)
    )
);
COMMENT ON TABLE party IS 'Cari kart: müşteri ve/veya tedarikçi.';
COMMENT ON COLUMN party.tax_id IS 'VKN (10) veya TCKN (11). Algoritmik kontrol uygulama katmanında (BR-01).';
-- TCKN'si bilinmeyen nihai tüketici (11111111111) birden çok kartta olabilir; diğerleri benzersiz.
CREATE UNIQUE INDEX ux_party_tax_id ON party(tax_id) WHERE tax_id <> '11111111111';
CREATE INDEX ix_party_title ON party(lower(title));

CREATE TABLE party_address (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    party_id        BIGINT       NOT NULL REFERENCES party(id) ON DELETE CASCADE,
    address_type    VARCHAR(10)  NOT NULL CHECK (address_type IN ('BILLING','SHIPPING')),
    address_line    VARCHAR(500) NOT NULL,
    district        VARCHAR(100),
    city            VARCHAR(100) NOT NULL,
    postal_code     VARCHAR(10),
    country_code    CHAR(2)      NOT NULL DEFAULT 'TR',
    is_default      BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_party_address_party ON party_address(party_id);
CREATE UNIQUE INDEX ux_party_address_default ON party_address(party_id, address_type) WHERE is_default;

CREATE TABLE party_contact (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    party_id    BIGINT       NOT NULL REFERENCES party(id) ON DELETE CASCADE,
    full_name   VARCHAR(150) NOT NULL,
    job_title   VARCHAR(100),
    phone       VARCHAR(30),
    email       VARCHAR(200)
);
CREATE INDEX ix_party_contact_party ON party_contact(party_id);

-- ---------------------------------------------------------------------
-- 3. STOK
-- ---------------------------------------------------------------------

CREATE TABLE warehouse (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        VARCHAR(20)  NOT NULL UNIQUE,
    name        VARCHAR(100) NOT NULL,
    address     VARCHAR(500),
    is_active   BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE product (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                VARCHAR(50)   NOT NULL UNIQUE,
    name                VARCHAR(250)  NOT NULL,
    product_type        VARCHAR(10)   NOT NULL CHECK (product_type IN ('GOODS','SERVICE')),
    unit_id             BIGINT        NOT NULL REFERENCES unit(id),
    vat_rate_id         BIGINT        NOT NULL REFERENCES vat_rate(id),
    barcode             VARCHAR(50),
    purchase_price      NUMERIC(18,4) CHECK (purchase_price >= 0),
    sales_price         NUMERIC(18,4) CHECK (sales_price >= 0),
    currency_code       CHAR(3)       NOT NULL DEFAULT 'TRY' REFERENCES currency(code),
    track_stock         BOOLEAN       NOT NULL DEFAULT TRUE,
    min_stock           NUMERIC(18,4) CHECK (min_stock >= 0),
    is_active           BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by          BIGINT REFERENCES app_user(id),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by          BIGINT REFERENCES app_user(id),
    version             INTEGER       NOT NULL DEFAULT 0,
    CONSTRAINT ck_product_service_no_stock CHECK (product_type = 'GOODS' OR track_stock = FALSE)
);
CREATE UNIQUE INDEX ux_product_barcode ON product(barcode) WHERE barcode IS NOT NULL;
CREATE INDEX ix_product_name ON product(lower(name));

CREATE TABLE despatch (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    despatch_no     VARCHAR(30)  NOT NULL,
    direction       VARCHAR(3)   NOT NULL CHECK (direction IN ('OUT','IN')),
    party_id        BIGINT       NOT NULL REFERENCES party(id),
    warehouse_id    BIGINT       NOT NULL REFERENCES warehouse(id),
    despatch_date   DATE         NOT NULL,
    shipping_address_id BIGINT   REFERENCES party_address(id),
    status          VARCHAR(10)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','APPROVED','INVOICED','CANCELLED')),
    description     VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by      BIGINT REFERENCES app_user(id),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by      BIGINT REFERENCES app_user(id),
    version         INTEGER      NOT NULL DEFAULT 0,
    UNIQUE (direction, party_id, despatch_no)
);
COMMENT ON TABLE despatch IS 'İrsaliye. OUT=satış/sevk, IN=alış/giriş.';
CREATE INDEX ix_despatch_party ON despatch(party_id);

CREATE TABLE despatch_line (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    despatch_id     BIGINT        NOT NULL REFERENCES despatch(id) ON DELETE CASCADE,
    line_no         SMALLINT      NOT NULL,
    product_id      BIGINT        NOT NULL REFERENCES product(id),
    quantity        NUMERIC(18,4) NOT NULL CHECK (quantity > 0),
    unit_id         BIGINT        NOT NULL REFERENCES unit(id),
    invoiced_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (invoiced_quantity >= 0),
    UNIQUE (despatch_id, line_no),
    CHECK (invoiced_quantity <= quantity)
);

-- ---------------------------------------------------------------------
-- 4. FATURA (satış + alış ortak tablo)
-- ---------------------------------------------------------------------

CREATE TABLE invoice (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    direction               VARCHAR(8)    NOT NULL CHECK (direction IN ('SALES','PURCHASE')),
    invoice_no              VARCHAR(30),
    ettn                    UUID,
    series_id               BIGINT        REFERENCES invoice_series(id),
    document_kind           VARCHAR(20)   CHECK (document_kind IN ('E_INVOICE','E_ARCHIVE','PAPER')),
    profile                 VARCHAR(20)   CHECK (profile IN ('TEMELFATURA','TICARIFATURA','EARSIVFATURA')),
    invoice_type            VARCHAR(20)   NOT NULL DEFAULT 'SATIS'
                                          CHECK (invoice_type IN ('SATIS','IADE','TEVKIFAT','ISTISNA','OZELMATRAH')),
    party_id                BIGINT        NOT NULL REFERENCES party(id),
    billing_address_id      BIGINT        REFERENCES party_address(id),
    warehouse_id            BIGINT        REFERENCES warehouse(id),
    issue_date              DATE          NOT NULL,
    issue_time              TIME,
    due_date                DATE,
    currency_code           CHAR(3)       NOT NULL DEFAULT 'TRY' REFERENCES currency(code),
    exchange_rate           NUMERIC(18,6) NOT NULL DEFAULT 1 CHECK (exchange_rate > 0),
    line_extension_amount   NUMERIC(18,2) NOT NULL DEFAULT 0,
    discount_total          NUMERIC(18,2) NOT NULL DEFAULT 0,
    tax_exclusive_amount    NUMERIC(18,2) NOT NULL DEFAULT 0,
    vat_total               NUMERIC(18,2) NOT NULL DEFAULT 0,
    withholding_total       NUMERIC(18,2) NOT NULL DEFAULT 0,
    payable_amount          NUMERIC(18,2) NOT NULL DEFAULT 0,
    status                  VARCHAR(15)   NOT NULL DEFAULT 'DRAFT'
                                          CHECK (status IN ('DRAFT','APPROVED','SENT','DELIVERED','ACCEPTED',
                                                            'REJECTED','CANCELLED','ERROR','REGISTERED')),
    original_invoice_id     BIGINT        REFERENCES invoice(id),
    inbox_document_id       BIGINT,       -- FK aşağıda (döngüsel bağımlılık)
    notes                   TEXT,
    approved_at             TIMESTAMPTZ,
    approved_by             BIGINT REFERENCES app_user(id),
    created_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by              BIGINT REFERENCES app_user(id),
    updated_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by              BIGINT REFERENCES app_user(id),
    version                 INTEGER       NOT NULL DEFAULT 0,
    CONSTRAINT ck_invoice_numbered CHECK (status = 'DRAFT' OR invoice_no IS NOT NULL),
    CONSTRAINT ck_invoice_return   CHECK (invoice_type <> 'IADE' OR original_invoice_id IS NOT NULL OR direction = 'PURCHASE')
);
COMMENT ON TABLE invoice IS 'Satış (SALES) ve alış (PURCHASE) faturaları. Alış faturası gelen kutusundan aktarılır (status=REGISTERED).';
COMMENT ON COLUMN invoice.payable_amount IS 'Ödenecek tutar = KDV dahil toplam - tevkifat.';
-- Satış faturasında numara/ETTN şirket genelinde, alışta tedarikçi bazında benzersiz (BR-03, BR-12)
CREATE UNIQUE INDEX ux_invoice_sales_no    ON invoice(invoice_no)           WHERE direction = 'SALES' AND invoice_no IS NOT NULL;
CREATE UNIQUE INDEX ux_invoice_purchase_no ON invoice(party_id, invoice_no) WHERE direction = 'PURCHASE';
CREATE UNIQUE INDEX ux_invoice_ettn        ON invoice(ettn)                 WHERE ettn IS NOT NULL;
CREATE INDEX ix_invoice_party_date ON invoice(party_id, issue_date);
CREATE INDEX ix_invoice_status     ON invoice(direction, status);

CREATE TABLE invoice_line (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id          BIGINT        NOT NULL REFERENCES invoice(id) ON DELETE CASCADE,
    line_no             SMALLINT      NOT NULL,
    product_id          BIGINT        REFERENCES product(id),
    description         VARCHAR(500)  NOT NULL,
    quantity            NUMERIC(18,4) NOT NULL CHECK (quantity > 0),
    unit_id             BIGINT        NOT NULL REFERENCES unit(id),
    unit_price          NUMERIC(18,4) NOT NULL CHECK (unit_price >= 0),
    discount_rate       NUMERIC(5,2)  NOT NULL DEFAULT 0 CHECK (discount_rate BETWEEN 0 AND 100),
    discount_amount     NUMERIC(18,2) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    line_amount         NUMERIC(18,2) NOT NULL,
    vat_rate            NUMERIC(5,2)  NOT NULL CHECK (vat_rate >= 0),
    vat_amount          NUMERIC(18,2) NOT NULL,
    withholding_code    VARCHAR(10),
    withholding_rate    NUMERIC(5,2)  CHECK (withholding_rate BETWEEN 0 AND 100),
    withholding_amount  NUMERIC(18,2) NOT NULL DEFAULT 0,
    exemption_code      VARCHAR(10),
    despatch_line_id    BIGINT        REFERENCES despatch_line(id),
    UNIQUE (invoice_id, line_no)
);
COMMENT ON COLUMN invoice_line.vat_rate IS 'Belge anındaki oran kopyalanır; vat_rate tablosu değişse de fatura değişmez.';
COMMENT ON COLUMN invoice_line.despatch_line_id IS 'Doluysa stok hareketi irsaliyeden gelmiştir; faturada tekrar üretilmez (STK-06).';

CREATE TABLE invoice_despatch (
    invoice_id      BIGINT NOT NULL REFERENCES invoice(id) ON DELETE CASCADE,
    despatch_id     BIGINT NOT NULL REFERENCES despatch(id),
    PRIMARY KEY (invoice_id, despatch_id)
);

CREATE TABLE invoice_status_history (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id      BIGINT       NOT NULL REFERENCES invoice(id) ON DELETE CASCADE,
    from_status     VARCHAR(15),
    to_status       VARCHAR(15)  NOT NULL,
    note            VARCHAR(500),
    changed_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    changed_by      BIGINT REFERENCES app_user(id)
);
CREATE INDEX ix_invoice_status_history_invoice ON invoice_status_history(invoice_id);

CREATE TABLE einvoice_submission (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id          BIGINT       NOT NULL REFERENCES invoice(id),
    attempt_no          SMALLINT     NOT NULL,
    integrator          VARCHAR(50)  NOT NULL DEFAULT 'MOCK',
    envelope_id         UUID,
    request_xml         TEXT         NOT NULL,
    response_code       VARCHAR(20),
    response_message    VARCHAR(1000),
    status              VARCHAR(10)  NOT NULL CHECK (status IN ('PENDING','SUCCESS','FAILED')),
    sent_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    responded_at        TIMESTAMPTZ,
    trace_id            VARCHAR(32),
    UNIQUE (invoice_id, attempt_no)
);
COMMENT ON TABLE einvoice_submission IS 'Entegratöre her gönderim denemesi ve yanıtı (FKS-05, FKS-07).';

-- ---------------------------------------------------------------------
-- 5. FATURA KABUL — GELEN KUTUSU
-- ---------------------------------------------------------------------

CREATE TABLE inbox_document (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source              VARCHAR(10)   NOT NULL CHECK (source IN ('E_INVOICE','EMAIL','PAPER')),
    received_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    sender_tax_id       VARCHAR(11),
    sender_title        VARCHAR(250),
    party_id            BIGINT        REFERENCES party(id),
    invoice_no          VARCHAR(30),
    ettn                UUID,
    profile             VARCHAR(20)   CHECK (profile IN ('TEMELFATURA','TICARIFATURA','EARSIVFATURA')),
    invoice_type        VARCHAR(20),
    issue_date          DATE,
    due_date            DATE,
    currency_code       CHAR(3)       REFERENCES currency(code),
    exchange_rate       NUMERIC(18,6),
    tax_exclusive_amount NUMERIC(18,2),
    vat_total           NUMERIC(18,2),
    payable_amount      NUMERIC(18,2),
    raw_xml             TEXT,
    attachment_id       BIGINT        REFERENCES attachment(id),
    status              VARCHAR(20)   NOT NULL DEFAULT 'NEW'
                                      CHECK (status IN ('NEW','IN_REVIEW','PENDING_APPROVAL','ACCEPTED','REJECTED','REGISTERED')),
    response_deadline   DATE,
    response_sent_at    TIMESTAMPTZ,
    reject_reason       VARCHAR(500),
    assigned_to         BIGINT        REFERENCES app_user(id),
    process_instance_id BIGINT,
    purchase_invoice_id BIGINT        REFERENCES invoice(id),
    decided_at          TIMESTAMPTZ,
    decided_by          BIGINT        REFERENCES app_user(id),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version             INTEGER       NOT NULL DEFAULT 0,
    CONSTRAINT ck_inbox_reject_reason CHECK (status <> 'REJECTED' OR reject_reason IS NOT NULL),
    CONSTRAINT ck_inbox_registered    CHECK (status <> 'REGISTERED' OR purchase_invoice_id IS NOT NULL)
);
COMMENT ON COLUMN inbox_document.response_deadline IS 'TICARIFATURA için alındıktan sonra 8 gün (BR-11).';
COMMENT ON COLUMN inbox_document.process_instance_id IS 'jBPM süreç örneği kimliği.';
CREATE UNIQUE INDEX ux_inbox_ettn ON inbox_document(ettn) WHERE ettn IS NOT NULL;
CREATE INDEX ix_inbox_status ON inbox_document(status);
CREATE INDEX ix_inbox_sender ON inbox_document(sender_tax_id, invoice_no);

ALTER TABLE invoice
    ADD CONSTRAINT fk_invoice_inbox_document FOREIGN KEY (inbox_document_id) REFERENCES inbox_document(id);

CREATE TABLE inbox_document_line (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    inbox_document_id   BIGINT        NOT NULL REFERENCES inbox_document(id) ON DELETE CASCADE,
    line_no             SMALLINT      NOT NULL,
    description         VARCHAR(500)  NOT NULL,
    seller_item_code    VARCHAR(50),
    quantity            NUMERIC(18,4) NOT NULL,
    unit_code           VARCHAR(5),
    unit_price          NUMERIC(18,4) NOT NULL,
    line_amount         NUMERIC(18,2) NOT NULL,
    vat_rate            NUMERIC(5,2)  NOT NULL,
    vat_amount          NUMERIC(18,2) NOT NULL,
    matched_product_id  BIGINT        REFERENCES product(id),
    UNIQUE (inbox_document_id, line_no)
);

CREATE TABLE inbox_check_result (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    inbox_document_id   BIGINT       NOT NULL REFERENCES inbox_document(id) ON DELETE CASCADE,
    check_code          VARCHAR(30)  NOT NULL
                                     CHECK (check_code IN ('PARTY_MATCH','DUPLICATE','TOTALS','VAT_CALC',
                                                           'DESPATCH_MATCH','PRODUCT_MATCH','DEADLINE')),
    result              VARCHAR(4)   NOT NULL CHECK (result IN ('PASS','WARN','FAIL')),
    message             VARCHAR(500),
    checked_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_inbox_check_doc ON inbox_check_result(inbox_document_id);

-- ---------------------------------------------------------------------
-- 6. FİNANS
-- ---------------------------------------------------------------------

CREATE TABLE treasury_account (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code            VARCHAR(20)  NOT NULL UNIQUE,
    name            VARCHAR(100) NOT NULL,
    account_type    VARCHAR(4)   NOT NULL CHECK (account_type IN ('CASH','BANK')),
    currency_code   CHAR(3)      NOT NULL DEFAULT 'TRY' REFERENCES currency(code),
    bank_name       VARCHAR(100),
    branch_name     VARCHAR(100),
    iban            VARCHAR(34),
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT ck_treasury_bank CHECK (account_type = 'CASH' OR (bank_name IS NOT NULL AND iban IS NOT NULL))
);
COMMENT ON TABLE treasury_account IS 'Kasa ve banka hesapları.';
CREATE UNIQUE INDEX ux_treasury_iban ON treasury_account(iban) WHERE iban IS NOT NULL;

CREATE TABLE cheque (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind            VARCHAR(16)   NOT NULL CHECK (kind IN ('CHEQUE','PROMISSORY_NOTE')),
    direction       VARCHAR(8)    NOT NULL CHECK (direction IN ('RECEIVED','ISSUED')),
    serial_no       VARCHAR(30)   NOT NULL,
    party_id        BIGINT        NOT NULL REFERENCES party(id),
    drawer_name     VARCHAR(250),
    bank_name       VARCHAR(100),
    branch_name     VARCHAR(100),
    issue_date      DATE,
    due_date        DATE          NOT NULL,
    amount          NUMERIC(18,2) NOT NULL CHECK (amount > 0),
    currency_code   CHAR(3)       NOT NULL DEFAULT 'TRY' REFERENCES currency(code),
    status          VARCHAR(15)   NOT NULL
                                  CHECK (status IN ('PORTFOLIO','ENDORSED','IN_BANK','COLLECTED','ISSUED',
                                                    'PAID','BOUNCED','RETURNED')),
    current_holder_party_id BIGINT REFERENCES party(id),
    treasury_account_id     BIGINT REFERENCES treasury_account(id),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by      BIGINT REFERENCES app_user(id),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version         INTEGER       NOT NULL DEFAULT 0
);
COMMENT ON COLUMN cheque.party_id IS 'Çeki aldığımız (RECEIVED) veya verdiğimiz (ISSUED) cari.';
COMMENT ON COLUMN cheque.current_holder_party_id IS 'Ciro edildiyse çekin şu an bulunduğu cari.';
CREATE INDEX ix_cheque_due ON cheque(status, due_date);

CREATE TABLE cheque_movement (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    cheque_id       BIGINT       NOT NULL REFERENCES cheque(id),
    from_status     VARCHAR(15),
    to_status       VARCHAR(15)  NOT NULL,
    movement_date   DATE         NOT NULL,
    party_id        BIGINT       REFERENCES party(id),
    treasury_account_id BIGINT   REFERENCES treasury_account(id),
    note            VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by      BIGINT REFERENCES app_user(id)
);
CREATE INDEX ix_cheque_movement_cheque ON cheque_movement(cheque_id);

CREATE TABLE payment (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payment_no          VARCHAR(30)   NOT NULL UNIQUE,
    direction           VARCHAR(10)   NOT NULL CHECK (direction IN ('COLLECTION','PAYMENT')),
    method              VARCHAR(16)   NOT NULL
                                      CHECK (method IN ('CASH','BANK_TRANSFER','CREDIT_CARD','CHEQUE','PROMISSORY_NOTE')),
    party_id            BIGINT        NOT NULL REFERENCES party(id),
    treasury_account_id BIGINT        REFERENCES treasury_account(id),
    cheque_id           BIGINT        REFERENCES cheque(id),
    payment_date        DATE          NOT NULL,
    amount              NUMERIC(18,2) NOT NULL CHECK (amount > 0),
    currency_code       CHAR(3)       NOT NULL DEFAULT 'TRY' REFERENCES currency(code),
    exchange_rate       NUMERIC(18,6) NOT NULL DEFAULT 1 CHECK (exchange_rate > 0),
    description         VARCHAR(500),
    status              VARCHAR(10)   NOT NULL DEFAULT 'POSTED' CHECK (status IN ('POSTED','CANCELLED')),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by          BIGINT REFERENCES app_user(id),
    version             INTEGER       NOT NULL DEFAULT 0,
    CONSTRAINT ck_payment_source CHECK (
        (method IN ('CHEQUE','PROMISSORY_NOTE') AND cheque_id IS NOT NULL) OR
        (method NOT IN ('CHEQUE','PROMISSORY_NOTE') AND treasury_account_id IS NOT NULL)
    )
);
COMMENT ON TABLE payment IS 'Tahsilat (COLLECTION) ve ödeme (PAYMENT) fişleri.';
CREATE INDEX ix_payment_party ON payment(party_id, payment_date);

CREATE TABLE payment_allocation (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payment_id      BIGINT        NOT NULL REFERENCES payment(id),
    invoice_id      BIGINT        NOT NULL REFERENCES invoice(id),
    amount          NUMERIC(18,2) NOT NULL CHECK (amount > 0),
    allocated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    allocated_by    BIGINT REFERENCES app_user(id),
    UNIQUE (payment_id, invoice_id)
);
COMMENT ON TABLE payment_allocation IS 'Fatura kapama. Toplamın faturanın payable_amount değerini aşmaması servis katmanında kilitle kontrol edilir (BR-10).';
CREATE INDEX ix_allocation_invoice ON payment_allocation(invoice_id);

CREATE TABLE treasury_movement (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    treasury_account_id BIGINT        NOT NULL REFERENCES treasury_account(id),
    movement_date       DATE          NOT NULL,
    movement_type       VARCHAR(15)   NOT NULL
                                      CHECK (movement_type IN ('COLLECTION','PAYMENT','TRANSFER_IN','TRANSFER_OUT',
                                                               'CHEQUE_COLLECT','CHEQUE_PAY','EXPENSE','INCOME','OPENING','REVERSAL')),
    amount_in           NUMERIC(18,2) NOT NULL DEFAULT 0 CHECK (amount_in >= 0),
    amount_out          NUMERIC(18,2) NOT NULL DEFAULT 0 CHECK (amount_out >= 0),
    description         VARCHAR(500),
    payment_id          BIGINT        REFERENCES payment(id),
    cheque_id           BIGINT        REFERENCES cheque(id),
    transfer_group      UUID,
    reversal_of_id      BIGINT        REFERENCES treasury_movement(id),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by          BIGINT REFERENCES app_user(id),
    CHECK ((amount_in > 0) <> (amount_out > 0))
);
COMMENT ON COLUMN treasury_movement.transfer_group IS 'Virmanın iki bacağını bağlar.';
CREATE INDEX ix_treasury_movement_acc ON treasury_movement(treasury_account_id, movement_date);

-- ---------------------------------------------------------------------
-- 7. HAREKET DEFTERLERİ (cari + stok)
-- ---------------------------------------------------------------------

CREATE TABLE party_transaction (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    party_id            BIGINT        NOT NULL REFERENCES party(id),
    txn_date            DATE          NOT NULL,
    due_date            DATE,
    source_type         VARCHAR(20)   NOT NULL
                                      CHECK (source_type IN ('SALES_INVOICE','PURCHASE_INVOICE','SALES_RETURN',
                                                             'PURCHASE_RETURN','COLLECTION','PAYMENT','CHEQUE',
                                                             'OPENING','ADJUSTMENT','REVERSAL')),
    invoice_id          BIGINT        REFERENCES invoice(id),
    payment_id          BIGINT        REFERENCES payment(id),
    cheque_id           BIGINT        REFERENCES cheque(id),
    description         VARCHAR(500),
    debit               NUMERIC(18,2) NOT NULL DEFAULT 0 CHECK (debit  >= 0),
    credit              NUMERIC(18,2) NOT NULL DEFAULT 0 CHECK (credit >= 0),
    currency_code       CHAR(3)       NOT NULL REFERENCES currency(code),
    exchange_rate       NUMERIC(18,6) NOT NULL DEFAULT 1,
    debit_try           NUMERIC(18,2) NOT NULL DEFAULT 0,
    credit_try          NUMERIC(18,2) NOT NULL DEFAULT 0,
    reversal_of_id      BIGINT        REFERENCES party_transaction(id),
    migration_batch_id  BIGINT,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by          BIGINT REFERENCES app_user(id),
    CHECK ((debit > 0) <> (credit > 0))
);
COMMENT ON TABLE party_transaction IS 'Cari hareket defteri. Borç=debit (cari bize borçlandı), Alacak=credit. Silinmez (BR-09).';
CREATE INDEX ix_party_txn_party_date ON party_transaction(party_id, txn_date);
CREATE INDEX ix_party_txn_invoice    ON party_transaction(invoice_id);
CREATE INDEX ix_party_txn_payment    ON party_transaction(payment_id);

CREATE TABLE stock_movement (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id          BIGINT        NOT NULL REFERENCES product(id),
    warehouse_id        BIGINT        NOT NULL REFERENCES warehouse(id),
    movement_date       DATE          NOT NULL,
    movement_type       VARCHAR(15)   NOT NULL
                                      CHECK (movement_type IN ('PURCHASE','SALE','SALES_RETURN','PURCHASE_RETURN',
                                                               'TRANSFER_IN','TRANSFER_OUT','COUNT_ADJ','OPENING','REVERSAL')),
    quantity            NUMERIC(18,4) NOT NULL CHECK (quantity <> 0),
    unit_cost           NUMERIC(18,4),
    despatch_line_id    BIGINT        REFERENCES despatch_line(id),
    invoice_line_id     BIGINT        REFERENCES invoice_line(id),
    transfer_group      UUID,
    reversal_of_id      BIGINT        REFERENCES stock_movement(id),
    description         VARCHAR(500),
    migration_batch_id  BIGINT,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by          BIGINT REFERENCES app_user(id)
);
COMMENT ON COLUMN stock_movement.quantity IS 'İşaretli miktar: giriş pozitif, çıkış negatif (ana birim cinsinden).';
CREATE INDEX ix_stock_mov_product_wh ON stock_movement(product_id, warehouse_id, movement_date);

-- ---------------------------------------------------------------------
-- 8. MUTABAKAT, GEÇİŞ, DENETİM
-- ---------------------------------------------------------------------

CREATE TABLE reconciliation (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    party_id        BIGINT        NOT NULL REFERENCES party(id),
    period_end      DATE          NOT NULL,
    balance         NUMERIC(18,2) NOT NULL,
    currency_code   CHAR(3)       NOT NULL REFERENCES currency(code),
    status          VARCHAR(10)   NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','SENT','CONFIRMED','DISPUTED')),
    sent_at         TIMESTAMPTZ,
    responded_at    TIMESTAMPTZ,
    counterparty_balance NUMERIC(18,2),
    note            VARCHAR(1000),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by      BIGINT REFERENCES app_user(id),
    UNIQUE (party_id, period_end, currency_code)
);

CREATE TABLE migration_batch (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entity          VARCHAR(30)   NOT NULL
                                  CHECK (entity IN ('PARTY','PRODUCT','PARTY_OPENING','STOCK_OPENING',
                                                    'TREASURY_OPENING','OPEN_INVOICE')),
    file_name       VARCHAR(255)  NOT NULL,
    file_sha256     CHAR(64)      NOT NULL,
    dry_run         BOOLEAN       NOT NULL,
    row_count       INTEGER       NOT NULL DEFAULT 0,
    success_count   INTEGER       NOT NULL DEFAULT 0,
    error_count     INTEGER       NOT NULL DEFAULT 0,
    source_control_total NUMERIC(18,2),
    target_control_total NUMERIC(18,2),
    status          VARCHAR(12)   NOT NULL CHECK (status IN ('VALIDATED','IMPORTED','FAILED','ROLLED_BACK')),
    started_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    finished_at     TIMESTAMPTZ,
    created_by      BIGINT REFERENCES app_user(id)
);

CREATE TABLE migration_error (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    migration_batch_id  BIGINT       NOT NULL REFERENCES migration_batch(id) ON DELETE CASCADE,
    row_no              INTEGER      NOT NULL,
    field               VARCHAR(100),
    message             VARCHAR(500) NOT NULL,
    raw_row             TEXT
);

ALTER TABLE party_transaction
    ADD CONSTRAINT fk_party_txn_migration FOREIGN KEY (migration_batch_id) REFERENCES migration_batch(id);
ALTER TABLE stock_movement
    ADD CONSTRAINT fk_stock_mov_migration FOREIGN KEY (migration_batch_id) REFERENCES migration_batch(id);

CREATE TABLE audit_log (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entity_type     VARCHAR(50)  NOT NULL,
    entity_id       BIGINT       NOT NULL,
    action          VARCHAR(30)  NOT NULL,
    old_value       JSONB,
    new_value       JSONB,
    user_id         BIGINT REFERENCES app_user(id),
    trace_id        VARCHAR(32),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_entity ON audit_log(entity_type, entity_id);

-- ---------------------------------------------------------------------
-- 9. GÖRÜNÜMLER (raporlar ve bakiyeler)
-- ---------------------------------------------------------------------

CREATE VIEW v_party_balance AS
SELECT p.id AS party_id,
       p.code,
       COALESCE(SUM(t.debit_try),  0) AS total_debit_try,
       COALESCE(SUM(t.credit_try), 0) AS total_credit_try,
       COALESCE(SUM(t.debit_try - t.credit_try), 0) AS balance_try
FROM party p
LEFT JOIN party_transaction t ON t.party_id = p.id
GROUP BY p.id, p.code;

CREATE VIEW v_stock_balance AS
SELECT product_id, warehouse_id, SUM(quantity) AS quantity
FROM stock_movement
GROUP BY product_id, warehouse_id;

CREATE VIEW v_invoice_open_amount AS
SELECT i.id AS invoice_id,
       i.direction,
       i.party_id,
       i.due_date,
       i.payable_amount,
       COALESCE(SUM(a.amount), 0) AS allocated_amount,
       i.payable_amount - COALESCE(SUM(a.amount), 0) AS open_amount
FROM invoice i
LEFT JOIN payment_allocation a ON a.invoice_id = i.id
WHERE i.status NOT IN ('DRAFT','CANCELLED','REJECTED')
GROUP BY i.id;

-- ---------------------------------------------------------------------
-- 10. BAŞLANGIÇ VERİLERİ
-- ---------------------------------------------------------------------

INSERT INTO currency (code, name, symbol) VALUES
    ('TRY', 'Türk Lirası', '₺'),
    ('USD', 'ABD Doları',  '$'),
    ('EUR', 'Euro',        '€');

INSERT INTO unit (code, name, ubl_code) VALUES
    ('ADET',  'Adet',     'C62'),
    ('KG',    'Kilogram', 'KGM'),
    ('LT',    'Litre',    'LTR'),
    ('M',     'Metre',    'MTR'),
    ('M2',    'Metrekare','MTK'),
    ('SAAT',  'Saat',     'HUR'),
    ('KOLI',  'Koli',     'CT');

INSERT INTO vat_rate (rate, name) VALUES
    (0,  'KDV %0'),
    (1,  'KDV %1'),
    (10, 'KDV %10'),
    (20, 'KDV %20');

INSERT INTO app_parameter (key, value, description) VALUES
    ('stock.allowNegative',          'false', 'Negatif stoğa düşen çıkışa izin ver (BR-14)'),
    ('risk.blockOnExceed',           'false', 'Risk limiti aşımında engelle (false = yalnızca uyar)'),
    ('inbox.approvalLimitTry',       '50000', 'Gelen fatura YONETICI onay limiti, TL (BR-13)'),
    ('inbox.commercialResponseDays', '8',     'Ticari fatura kabul/ret süresi, gün (BR-11)'),
    ('invoice.maxDaysAfterDespatch', '7',     'İrsaliyeden sonra fatura düzenleme süresi, gün (BR-05)');
