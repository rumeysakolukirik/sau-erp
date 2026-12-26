-- Sprint 15: e-postayla gelen faturalar (EPS-04). Fatura posta kutusu okunur, ekler burada iz bırakır.

CREATE TABLE inbox_mail (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    message_key    CHAR(64)     NOT NULL UNIQUE,
    sender_address VARCHAR(320) NOT NULL,
    sender_name    VARCHAR(250),
    subject        VARCHAR(500),
    sent_at        TIMESTAMPTZ  NOT NULL,
    fetched_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    party_id       BIGINT       REFERENCES party(id)
);
COMMENT ON COLUMN inbox_mail.message_key IS 'Message-ID ve gönderenden üretilen SHA-256; aynı e-posta iki kez işlenmez.';
COMMENT ON COLUMN inbox_mail.party_id IS 'Gönderen adresi kartında yazılı olan tedarikçi; boşsa gönderen tanınmıyor.';

CREATE TABLE inbox_mail_file (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    mail_id           BIGINT       NOT NULL REFERENCES inbox_mail(id),
    file_name         VARCHAR(255) NOT NULL,
    file_type         VARCHAR(5)   NOT NULL CHECK (file_type IN ('XML','PDF','OTHER')),
    sha256            CHAR(64),
    attachment_id     BIGINT       REFERENCES attachment(id),
    status            VARCHAR(11)  NOT NULL CHECK (status IN ('IMPORTED','WAITING','QUARANTINED','DUPLICATE','REJECTED','DISMISSED')),
    reason            VARCHAR(500),
    inbox_document_id BIGINT       REFERENCES inbox_document(id),
    decided_at        TIMESTAMPTZ,
    decided_by        BIGINT       REFERENCES app_user(id),
    CONSTRAINT ck_mail_file_imported CHECK (status <> 'IMPORTED' OR inbox_document_id IS NOT NULL),
    CONSTRAINT ck_mail_file_stored   CHECK (status NOT IN ('WAITING','QUARANTINED') OR attachment_id IS NOT NULL)
);
COMMENT ON COLUMN inbox_mail_file.status IS
    'IMPORTED: gelen kutusunda; WAITING: elle tamamlanacak; QUARANTINED: gönderen tanınmıyor; DUPLICATE: daha önce geldi; REJECTED: tür, boyut veya içerik uygun değil; DISMISSED: kullanıcı fatura saymadı.';
CREATE INDEX ix_mail_file_mail ON inbox_mail_file(mail_id);
CREATE INDEX ix_mail_file_sha ON inbox_mail_file(sha256);
CREATE INDEX ix_mail_file_open ON inbox_mail_file(status) WHERE status IN ('WAITING','QUARANTINED');

-- Tek satır: son okuma ne zaman oldu, hata var mı
CREATE TABLE inbox_mail_state (
    id              SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    last_attempt_at TIMESTAMPTZ,
    last_success_at TIMESTAMPTZ,
    last_error      VARCHAR(500)
);
INSERT INTO inbox_mail_state DEFAULT VALUES;
