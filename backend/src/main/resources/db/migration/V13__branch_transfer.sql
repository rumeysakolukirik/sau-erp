-- Sprint 17: gün sonu satışı, elde kalacak miktar ve şubeler arası transfer (SUB-02, SKT-03, TRF-01..03, BR-31, BR-33)

CREATE TABLE branch_sales_file (
    id          BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    file_name   VARCHAR(255) NOT NULL,
    sha256      CHAR(64)     NOT NULL UNIQUE,
    row_count   INTEGER      NOT NULL,
    uploaded_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    uploaded_by BIGINT       REFERENCES app_user(id)
);
COMMENT ON COLUMN branch_sales_file.sha256 IS 'Aynı dosya ikinci kez işlenmesin (SUB-02).';

CREATE TABLE branch_sale (
    id           BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    file_id      BIGINT        NOT NULL REFERENCES branch_sales_file(id),
    warehouse_id BIGINT        NOT NULL REFERENCES warehouse(id),
    sale_date    DATE          NOT NULL,
    product_id   BIGINT        NOT NULL REFERENCES product(id),
    quantity     NUMERIC(18,4) NOT NULL CHECK (quantity > 0),
    amount_try   NUMERIC(18,2) NOT NULL CHECK (amount_try >= 0),
    UNIQUE (warehouse_id, sale_date, product_id)
);
CREATE INDEX ix_branch_sale_file ON branch_sale (file_id);

CREATE SEQUENCE branch_transfer_no_seq;

CREATE TABLE branch_transfer (
    id                  BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transfer_no         VARCHAR(30)  UNIQUE,
    origin              VARCHAR(10)  NOT NULL CHECK (origin IN ('PROPOSAL','MANUAL')),
    status              VARCHAR(10)  NOT NULL CHECK (status IN ('PROPOSED','APPROVED','SHIPPED','RECEIVED','REJECTED','CANCELLED')),
    from_warehouse_id   BIGINT       NOT NULL REFERENCES warehouse(id),
    to_warehouse_id     BIGINT       NOT NULL REFERENCES warehouse(id),
    movement_group      UUID         NOT NULL,
    process_instance_id VARCHAR(36),
    note                VARCHAR(500),
    -- Önerinin hesabı; karar verenin gördüğü sayılar sonradan değişmez
    days_left           INTEGER,
    from_stock          NUMERIC(18,4),
    from_daily_sales    NUMERIC(18,4),
    to_stock            NUMERIC(18,4),
    to_daily_sales      NUMERIC(18,4),
    waste_before        NUMERIC(18,4),
    waste_after         NUMERIC(18,4),
    unit_cost           NUMERIC(18,4),
    transport_cost_try  NUMERIC(18,2),
    saved_try           NUMERIC(18,2),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by          BIGINT       REFERENCES app_user(id),
    escalated_at        TIMESTAMPTZ,
    decided_at          TIMESTAMPTZ,
    decided_by          BIGINT       REFERENCES app_user(id),
    reject_reason       VARCHAR(500),
    vehicle_plate       VARCHAR(20),
    shipped_at          TIMESTAMPTZ,
    shipped_by          BIGINT       REFERENCES app_user(id),
    received_at         TIMESTAMPTZ,
    received_by         BIGINT       REFERENCES app_user(id),
    version             INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT ck_transfer_ends CHECK (from_warehouse_id <> to_warehouse_id),
    -- Sevk irsaliyesi numarası olmadan çıkış yapılamaz (TRF-03)
    CONSTRAINT ck_transfer_despatch_note CHECK (status NOT IN ('SHIPPED','RECEIVED') OR (transfer_no IS NOT NULL AND shipped_at IS NOT NULL)),
    CONSTRAINT ck_transfer_reject CHECK (status <> 'REJECTED' OR reject_reason IS NOT NULL),
    CONSTRAINT ck_transfer_calculation CHECK (origin = 'MANUAL' OR saved_try IS NOT NULL)
);
CREATE INDEX ix_branch_transfer_open ON branch_transfer (status) WHERE status IN ('PROPOSED','APPROVED','SHIPPED');

CREATE TABLE branch_transfer_line (
    id                BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transfer_id       BIGINT        NOT NULL REFERENCES branch_transfer(id),
    line_no           INTEGER       NOT NULL,
    product_id        BIGINT        NOT NULL REFERENCES product(id),
    lot_id            BIGINT        REFERENCES stock_lot(id),
    quantity          NUMERIC(18,4) NOT NULL CHECK (quantity > 0),
    received_quantity NUMERIC(18,4),
    difference_kind   VARCHAR(10)   CHECK (difference_kind IN ('WASTE','COUNT','RETURN')),
    difference_note   VARCHAR(500),
    difference_at     TIMESTAMPTZ,
    difference_by     BIGINT        REFERENCES app_user(id),
    UNIQUE (transfer_id, line_no),
    CONSTRAINT ck_transfer_received CHECK (received_quantity BETWEEN 0 AND quantity),
    CONSTRAINT ck_transfer_difference CHECK (difference_kind IS NULL OR (received_quantity < quantity AND difference_note IS NOT NULL))
);
COMMENT ON COLUMN branch_transfer_line.difference_kind IS 'Boşken eksik teslim açık kalır (BR-31).';
CREATE INDEX ix_branch_transfer_line_lot ON branch_transfer_line (lot_id);

ALTER TABLE radar_finding DROP CONSTRAINT radar_finding_doc_type_check;
ALTER TABLE radar_finding ADD CONSTRAINT radar_finding_doc_type_check
    CHECK (doc_type IN ('DESPATCH','INVOICE','INBOX','PAYMENT','PRODUCT','LOT'));

INSERT INTO app_parameter (key, description, group_name, label, value_type, min_value, max_value, sort_no) VALUES
    ('transfer.salesDays',        'Şubenin günlük satış hızı bu kadar günün gün sonu dosyalarından hesaplanır; stoğun olmadığı günler sayılmaz', 'Transfer', 'Satış hızı için geriye bakılan gün', 'INTEGER', 1, 365, 90),
    ('transfer.transitDays',      'Yolda geçen süre alıcı şubenin satış gününden düşülür; 0 aynı gün teslim demektir', 'Transfer', 'Yolda geçen gün', 'INTEGER', 0, 30, 91),
    ('transfer.transportCostTry', 'Bir transferin taşıma masrafı; kurtarılan tutar bundan azsa öneri çıkmaz', 'Transfer', 'Taşıma masrafı (TL)', 'DECIMAL', 0, 1000000, 92),
    ('transfer.approvalHours',    'Bölge müdürü bu sürede karar vermezse öneri yöneticiye geçer (AKS-02)', 'Transfer', 'Bölge müdürünün yanıt süresi (saat)', 'INTEGER', 1, 240, 93);
INSERT INTO app_parameter_history (parameter_key, value, valid_from, note) VALUES
    ('transfer.salesDays',        '28',  DATE '2000-01-01', 'Başlangıç değeri'),
    ('transfer.transitDays',      '0',   DATE '2000-01-01', 'Başlangıç değeri'),
    ('transfer.transportCostTry', '500', DATE '2000-01-01', 'Başlangıç değeri'),
    ('transfer.approvalHours',    '24',  DATE '2000-01-01', 'Başlangıç değeri');
