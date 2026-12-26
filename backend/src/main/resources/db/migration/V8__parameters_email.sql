-- Sprint 12: Parametre Merkezi (PRM-01, PRM-02), giden e-posta (EPS-01..03) ve iş kuralı düzeltmeleri.
-- V7, sorgu indeksleri dalında (gunluk/2026-12-21-sorgu-indeksleri) kullanıldığı için atlandı.

-- ---------------------------------------------------------------------
-- 1. Parametre Merkezi
-- ---------------------------------------------------------------------
-- Değer artık tarihçede tutulur: belgenin kendi tarihinde geçerli olan değer sonradan da bulunabilir (BR-23).
ALTER TABLE app_parameter
    ADD COLUMN group_name  VARCHAR(50),
    ADD COLUMN label       VARCHAR(150),
    ADD COLUMN value_type  VARCHAR(10),
    ADD COLUMN min_value   NUMERIC(18,2),
    ADD COLUMN max_value   NUMERIC(18,2),
    ADD COLUMN choices     VARCHAR(200),
    ADD COLUMN sort_no     SMALLINT NOT NULL DEFAULT 0;

CREATE TABLE app_parameter_history (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parameter_key   VARCHAR(100) NOT NULL REFERENCES app_parameter(key),
    value           VARCHAR(500) NOT NULL,
    valid_from      DATE         NOT NULL,
    note            VARCHAR(300),
    changed_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    changed_by      BIGINT REFERENCES app_user(id)
);
COMMENT ON TABLE app_parameter_history IS 'Geçerli değer: valid_from <= gün olan en yeni kayıt. Satır silinmez ve değiştirilmez.';
CREATE INDEX ix_parameter_history ON app_parameter_history(parameter_key, valid_from DESC, id DESC);

INSERT INTO app_parameter (key, value, description) VALUES
    ('invoice.selfApprovalLimitTry',  '50000', 'Bu tutarın (TL) üstündeki satış faturasını taslağı hazırlayan kişi onaylayamaz (BR-26)'),
    ('invoice.eArchiveCancelDays',    '8',     'e-Arşiv faturanın alıcıya iletilmesinden sonra iptal edilebileceği süre (BR-17)'),
    ('desk.uninvoicedDespatchDays',   '5',     'Onaylı satış irsaliyesi bu kadar gün faturalanmazsa Bugün Masası''na düşer (KR-01)'),
    ('reminder.dueDays',              '-3,1,7,15', 'Vade hatırlatma taslağının hazırlanacağı günler. Eksi değer vadeden öncesidir (EPS-02)');

INSERT INTO app_parameter_history (parameter_key, value, valid_from, note)
SELECT key, value, DATE '2000-01-01', 'Başlangıç değeri' FROM app_parameter;

ALTER TABLE app_parameter DROP COLUMN value, DROP COLUMN updated_at, DROP COLUMN updated_by;

UPDATE app_parameter p SET group_name = v.g, label = v.l, value_type = v.t, min_value = v.mn, max_value = v.mx,
                           choices = v.c, sort_no = v.s
FROM (VALUES
    ('stock.allowNegative',          'Stok',            'Negatif stoğa izin ver',                       'BOOLEAN', NULL::numeric, NULL::numeric, NULL, 10),
    ('risk.blockOnExceed',           'Risk',            'Risk limiti aşımında engelle',                 'BOOLEAN', NULL, NULL, NULL, 20),
    ('inbox.approvalLimitTry',       'Fatura kabul',    'Yönetici onay limiti (TL)',                    'DECIMAL', 0, 1000000000, NULL, 30),
    ('inbox.commercialResponseDays', 'Fatura kabul',    'Ticari fatura yanıt süresi (gün)',             'INTEGER', 1, 60, NULL, 31),
    ('inbox.dueSoonDays',            'Fatura kabul',    'Yanıt süresi uyarısı (kala gün)',              'INTEGER', 0, 30, NULL, 32),
    ('inbox.despatchMatchDays',      'Fatura kabul',    'İrsaliye eşleştirme toleransı (gün)',          'INTEGER', 0, 90, NULL, 33),
    ('invoice.maxDaysAfterDespatch', 'Fatura',          'İrsaliyeden sonra fatura süresi (gün)',        'INTEGER', 1, 60, NULL, 40),
    ('invoice.eArchiveCancelDays',   'Fatura',          'e-Arşiv iptal süresi (gün)',                   'INTEGER', 1, 60, NULL, 41),
    ('invoice.selfApprovalLimitTry', 'Fatura',          'Tek kişiyle onay limiti (TL)',                 'DECIMAL', 0, 1000000000, NULL, 42),
    ('invoice.defaultProfile',       'Fatura',          'Varsayılan e-Fatura senaryosu',                'CHOICE',  NULL, NULL, 'TEMELFATURA,TICARIFATURA', 43),
    ('invoice.prefix.E_INVOICE',     'Fatura',          'e-Fatura seri öneki',                          'PREFIX',  NULL, NULL, NULL, 44),
    ('invoice.prefix.E_ARCHIVE',     'Fatura',          'e-Arşiv seri öneki',                           'PREFIX',  NULL, NULL, NULL, 45),
    ('desk.uninvoicedDespatchDays',  'Bugün Masası',    'Faturasız irsaliye bekleme süresi (gün)',      'INTEGER', 0, 60, NULL, 50),
    ('reminder.dueDays',             'Hatırlatma',      'Vade hatırlatma günleri',                      'DAY_LIST', -60, 365, NULL, 60)
) AS v(k, g, l, t, mn, mx, c, s) WHERE p.key = v.k;

ALTER TABLE app_parameter
    ALTER COLUMN group_name SET NOT NULL,
    ALTER COLUMN label SET NOT NULL,
    ALTER COLUMN value_type SET NOT NULL,
    ADD CONSTRAINT ck_parameter_type CHECK (value_type IN ('BOOLEAN','INTEGER','DECIMAL','CHOICE','PREFIX','DAY_LIST'));

-- ---------------------------------------------------------------------
-- 2. Giden e-posta kuyruğu (transactional outbox)
-- ---------------------------------------------------------------------
-- E-posta, işi yapan transaction içinde bu tabloya yazılır; gönderimi ayrı bir görev yapar. Böylece posta sunucusu
-- kapalıyken fatura kabulü durmaz, geri alınan bir iş için de e-posta gitmez.
CREATE TABLE email_message (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind              VARCHAR(20)  NOT NULL CHECK (kind IN ('APPROVAL_REQUEST','APPROVAL_RESULT','DAILY_SUMMARY',
                                                            'INVOICE','STATEMENT','DUE_REMINDER','TEST')),
    status            VARCHAR(10)  NOT NULL CHECK (status IN ('DRAFT','PENDING','SENDING','SENT','FAILED','CANCELLED')),
    event_key         VARCHAR(150) UNIQUE,
    recipient         VARCHAR(200),
    subject           VARCHAR(250) NOT NULL,
    body_text         TEXT         NOT NULL,
    body_html         TEXT,
    attachment_name   VARCHAR(255),
    attachment_data   BYTEA,
    party_id          BIGINT REFERENCES party(id),
    invoice_id        BIGINT REFERENCES invoice(id),
    attempts          SMALLINT     NOT NULL DEFAULT 0,
    next_attempt_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_error        VARCHAR(500),
    sent_at           TIMESTAMPTZ,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by        BIGINT REFERENCES app_user(id),
    approved_by       BIGINT REFERENCES app_user(id),
    CONSTRAINT ck_email_recipient CHECK (status IN ('DRAFT','CANCELLED') OR recipient IS NOT NULL)
);
COMMENT ON COLUMN email_message.event_key IS 'Aynı olay için ikinci e-postayı engeller (ör. inbox-approval:12:3).';
CREATE INDEX ix_email_queue ON email_message(next_attempt_at) WHERE status IN ('PENDING','SENDING');
CREATE INDEX ix_email_party ON email_message(party_id) WHERE party_id IS NOT NULL;

ALTER TABLE app_user
    ADD COLUMN notification_email   VARCHAR(200),
    ADD COLUMN notify_approvals     BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN notify_daily_summary BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN last_roles           VARCHAR(100);
COMMENT ON COLUMN app_user.last_roles IS 'Son girişte görülen roller; yalnızca bildirim alıcısını bulmak için. Yetki kontrolü her zaman token''dan yapılır.';

-- ---------------------------------------------------------------------
-- 3. İş kuralları
-- ---------------------------------------------------------------------
-- BR-24: itirazlı faturaya otomatik hatırlatma gitmez
ALTER TABLE invoice
    ADD COLUMN disputed_at  TIMESTAMPTZ,
    ADD COLUMN dispute_note VARCHAR(500);

-- BR-25: temel e-Faturada ret, sistem dışında yapılan itirazın bilgisiyle kaydedilir
ALTER TABLE inbox_document
    ADD COLUMN objection_method    VARCHAR(20) CHECK (objection_method IN ('KEP','NOTER','TAAHHUTLU_MEKTUP')),
    ADD COLUMN objection_reference VARCHAR(100),
    ADD COLUMN objection_date      DATE;
