-- Sprint 16: şube, bölge ve SKT'li parti takibi (SUB-01, SKT-01..04, BR-29, BR-30)

CREATE TABLE region (
    id    BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code  VARCHAR(20)  NOT NULL UNIQUE,
    name  VARCHAR(100) NOT NULL
);

-- Mevcut depolar merkez deposu sayılır; şube mutlaka bir bölgeye bağlıdır.
ALTER TABLE warehouse
    ADD COLUMN kind      VARCHAR(10) NOT NULL DEFAULT 'CENTRAL' CHECK (kind IN ('CENTRAL','BRANCH')),
    ADD COLUMN region_id BIGINT REFERENCES region(id),
    ADD CONSTRAINT ck_warehouse_branch_region CHECK (kind = 'CENTRAL' OR region_id IS NOT NULL);
CREATE INDEX ix_warehouse_region ON warehouse (region_id);

-- Kullanıcının görebildiği alan: bölge müdüründe bölge, şube çalışanında şube.
ALTER TABLE app_user
    ADD COLUMN region_id    BIGINT REFERENCES region(id),
    ADD COLUMN warehouse_id BIGINT REFERENCES warehouse(id);

-- Tarih türü doluysa ürün partiyle izlenir. STT: son tüketim tarihi, TETT: tavsiye edilen tüketim tarihi.
ALTER TABLE product
    ADD COLUMN expiry_kind      VARCHAR(4) CHECK (expiry_kind IN ('STT','TETT')),
    ADD COLUMN expiry_warn_days INTEGER    CHECK (expiry_warn_days BETWEEN 0 AND 365),
    ADD CONSTRAINT ck_product_expiry_stock CHECK (expiry_kind IS NULL OR track_stock);

CREATE TABLE stock_lot (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id      BIGINT       NOT NULL REFERENCES product(id),
    lot_no          VARCHAR(50)  NOT NULL,
    expiry_date     DATE         NOT NULL,
    expiry_kind     VARCHAR(4)   NOT NULL CHECK (expiry_kind IN ('STT','TETT')),
    -- Yalnızca tarihi geçen TETT partisi için yetkilinin "satılabilir" kararı (BR-29)
    sale_allowed_at TIMESTAMPTZ,
    sale_allowed_by BIGINT       REFERENCES app_user(id),
    sale_note       VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (product_id, lot_no),
    CONSTRAINT ck_lot_allow_tett CHECK (sale_allowed_at IS NULL OR (expiry_kind = 'TETT' AND sale_note IS NOT NULL))
);
CREATE INDEX ix_stock_lot_expiry ON stock_lot (expiry_date);

ALTER TABLE stock_movement
    ADD COLUMN lot_id     BIGINT REFERENCES stock_lot(id),
    ADD COLUMN lot_reason VARCHAR(300);
CREATE INDEX ix_stock_movement_lot ON stock_movement (lot_id, warehouse_id) WHERE lot_id IS NOT NULL;

ALTER TABLE stock_movement DROP CONSTRAINT stock_movement_movement_type_check;
ALTER TABLE stock_movement ADD CONSTRAINT stock_movement_movement_type_check
    CHECK (movement_type IN ('PURCHASE','SALE','SALES_RETURN','PURCHASE_RETURN','TRANSFER_IN','TRANSFER_OUT',
                             'COUNT_ADJ','OPENING','REVERSAL','WASTE'));

-- Alış satırında gelen parti yazılır; satış satırında istenirse parti seçilir, seçilmezse en yakın tarihli çıkar.
ALTER TABLE despatch_line
    ADD COLUMN lot_no      VARCHAR(50),
    ADD COLUMN expiry_date DATE,
    ADD COLUMN lot_id      BIGINT REFERENCES stock_lot(id),
    ADD COLUMN lot_reason  VARCHAR(300);

INSERT INTO app_parameter (key, description, group_name, label, value_type, min_value, max_value, sort_no) VALUES
    ('expiry.warnDays', 'Partinin tarihine bu kadar gün kala uyarı verilir; ürün kartında ayrıca süre yazılabilir', 'SKT', 'Tarihi yaklaşan ürün uyarısı (gün)', 'INTEGER', 0, 365, 80);
INSERT INTO app_parameter_history (parameter_key, value, valid_from, note) VALUES
    ('expiry.warnDays', '10', DATE '2000-01-01', 'Başlangıç değeri');
