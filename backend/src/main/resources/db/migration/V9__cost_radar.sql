-- Sprint 13: ağırlıklı ortalama maliyet (MAL-01..03) ve Kaçak Radarı (KR-01..04, 06, 07, 08, 10; RAD-01..10).

-- Numune ve konsinye irsaliye faturaya dönmeyebilir; KR-01 bunları aramaz
ALTER TABLE despatch
    ADD COLUMN purpose VARCHAR(12) NOT NULL DEFAULT 'SALE' CHECK (purpose IN ('SALE','SAMPLE','CONSIGNMENT'));

-- Avans olarak işaretlenen tahsilat "boşta" sayılmaz (KR-07)
ALTER TABLE payment ADD COLUMN is_advance BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE radar_finding (
    id                       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    rule_code                VARCHAR(5)    NOT NULL,
    finding_key              VARCHAR(150)  NOT NULL UNIQUE,
    status                   VARCHAR(12)   NOT NULL CHECK (status IN ('WATCHING','OPEN','IN_REVIEW','RESOLVED','FALSE_ALARM')),
    minor                    BOOLEAN       NOT NULL DEFAULT FALSE,
    amount_try               NUMERIC(18,2) NOT NULL CHECK (amount_try >= 0),
    detail                   VARCHAR(600)  NOT NULL,
    doc_type                 VARCHAR(10)   NOT NULL CHECK (doc_type IN ('DESPATCH','INVOICE','INBOX','PAYMENT','PRODUCT')),
    doc_id                   BIGINT        NOT NULL,
    doc_no                   VARCHAR(50)   NOT NULL,
    party_id                 BIGINT        REFERENCES party(id),
    due_date                 DATE          NOT NULL,
    assigned_role            VARCHAR(10)   NOT NULL,
    assigned_to              BIGINT        REFERENCES app_user(id),
    first_seen_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    last_seen_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    false_alarm_reason       VARCHAR(500),
    false_alarm_requested_by BIGINT        REFERENCES app_user(id),
    closed_at                TIMESTAMPTZ,
    closed_by                BIGINT        REFERENCES app_user(id),
    close_note               VARCHAR(500),
    recovered_try            NUMERIC(18,2) CHECK (recovered_try >= 0),
    CONSTRAINT ck_radar_closed CHECK ((status IN ('RESOLVED','FALSE_ALARM')) = (closed_at IS NOT NULL)),
    CONSTRAINT ck_radar_reason CHECK (status <> 'FALSE_ALARM' OR false_alarm_reason IS NOT NULL)
);
COMMENT ON COLUMN radar_finding.finding_key IS 'Aynı durum için ikinci bulgu açılmasını engeller (RAD-04).';
COMMENT ON COLUMN radar_finding.minor IS 'TL etkisi alt sınırın altındaki fiyat bulgusu; listede varsayılan olarak gizlidir.';
COMMENT ON COLUMN radar_finding.closed_by IS 'Boşsa durum ortadan kalktığı için tarama kapatmıştır.';
CREATE INDEX ix_radar_status ON radar_finding(status, amount_try DESC);

CREATE TABLE radar_scan (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    trigger_type VARCHAR(10)  NOT NULL CHECK (trigger_type IN ('NIGHTLY','DOCUMENT','MANUAL')),
    status       VARCHAR(7)   NOT NULL CHECK (status IN ('SUCCESS','FAILED')),
    started_at   TIMESTAMPTZ  NOT NULL,
    finished_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    detected     INTEGER      NOT NULL DEFAULT 0,
    opened       INTEGER      NOT NULL DEFAULT 0,
    closed       INTEGER      NOT NULL DEFAULT 0,
    error        VARCHAR(500)
);
CREATE INDEX ix_radar_scan_success ON radar_scan(finished_at DESC) WHERE status = 'SUCCESS';

INSERT INTO app_parameter (key, description, group_name, label, value_type, min_value, max_value, sort_no) VALUES
    ('radar.priceRisePercent',            'Alış fiyatı, beklenen fiyatın bu oranda üstüne çıkarsa sessiz zam sayılır (KR-02)', 'Radar', 'Sessiz zam eşiği (%)', 'DECIMAL', 0, 1000, 70),
    ('radar.monthlyPriceIncreasePercent', 'Olağan fiyat artışı; eski alış fiyatı bu oranla güncellenip karşılaştırılır (KR-02, RAD-09)', 'Radar', 'Beklenen aylık fiyat artışı (%)', 'DECIMAL', 0, 100, 71),
    ('radar.minPriceImpactTry',           'TL etkisi bunun altındaki fiyat bulguları (KR-02, KR-03) listede gizlenir', 'Radar', 'Fiyat bulgusu için en düşük TL etkisi', 'DECIMAL', 0, 1000000000, 72),
    ('radar.idleReceivableDays',          'Vadesi geçmiş faturada bu kadar gün işlem yapılmazsa bulgu açılır (KR-06)', 'Radar', 'Unutulan alacak süresi (gün)', 'INTEGER', 1, 365, 73),
    ('radar.deadStockDays',               'Bu kadar gündür alınıp satılmayan ürün ölü stok sayılır (KR-08)', 'Radar', 'Ölü stok süresi (gün)', 'INTEGER', 1, 3650, 74),
    ('radar.deadlineDays',                'Kabul, ret veya iptal süresinin bitmesine bu kadar gün kala bulgu açılır (KR-10)', 'Radar', 'Süre uyarısı (kala gün)', 'INTEGER', 0, 30, 75),
    ('radar.duplicateDays',               'Benzer mükerrer aranırken iki fatura tarihi arasındaki en büyük fark (KR-04)', 'Radar', 'Mükerrer arama aralığı (gün)', 'INTEGER', 0, 365, 76),
    ('radar.resolveDays',                 'Yasal süresi olmayan bulgunun çözülmesi için verilen süre', 'Radar', 'Bulgu çözme süresi (gün)', 'INTEGER', 1, 90, 77),
    ('radar.falseAlarmSecondPersonTry',   'Bu tutarın üstündeki bulguyu yanlış alarm saymak ikinci kişinin onayını ister', 'Radar', 'Yanlış alarmda ikinci onay sınırı (TL)', 'DECIMAL', 0, 1000000000, 78);

INSERT INTO app_parameter_history (parameter_key, value, valid_from, note)
SELECT k, v, DATE '2000-01-01', 'Başlangıç değeri' FROM (VALUES
    ('radar.priceRisePercent', '5'), ('radar.monthlyPriceIncreasePercent', '2.2'), ('radar.minPriceImpactTry', '500'),
    ('radar.idleReceivableDays', '15'), ('radar.deadStockDays', '180'), ('radar.deadlineDays', '2'),
    ('radar.duplicateDays', '10'), ('radar.resolveDays', '7'), ('radar.falseAlarmSecondPersonTry', '50000')) AS x(k, v);
