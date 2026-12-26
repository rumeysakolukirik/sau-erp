-- Sprint 14: gelen fatura onayı jBPM süreciyle yürür (AKS-01, AKS-03).

-- jBPM 10.2 çalışma tabloları. Motorun kendi Flyway'i kapalıdır; şemayı yalnızca bu dosyalar yönetir.
CREATE TABLE process_instances (
    id              CHAR(36)          NOT NULL PRIMARY KEY,
    payload         BYTEA             NOT NULL,
    process_id      CHARACTER VARYING NOT NULL,
    version         BIGINT,
    process_version CHARACTER VARYING
);
CREATE INDEX idx_process_instances_process_id ON process_instances (process_id, id, process_version);

CREATE TABLE correlation_instances (
    id                     CHAR(36)    NOT NULL PRIMARY KEY,
    encoded_correlation_id VARCHAR(36) NOT NULL UNIQUE,
    correlated_id          VARCHAR(36) NOT NULL,
    correlation            CHARACTER VARYING NOT NULL,
    version                BIGINT
);
CREATE INDEX idx_correlation_instances_encoded_id ON correlation_instances (encoded_correlation_id);
CREATE INDEX idx_correlation_instances_correlated_id ON correlation_instances (correlated_id);

CREATE TABLE business_key_mapping (
    business_key        CHAR(255) NOT NULL PRIMARY KEY,
    process_instance_id CHAR(36)  NOT NULL REFERENCES process_instances(id) ON DELETE CASCADE
);
CREATE INDEX idx_business_key_process_instance_id ON business_key_mapping (process_instance_id);

CREATE TABLE event_types (
    process_instance_id CHAR(36)     NOT NULL,
    event_type          VARCHAR(256) NOT NULL,
    PRIMARY KEY (process_instance_id, event_type)
);

-- Motor biten süreci siler; hangi adımda kimin ne zaman ne yaptığı burada kalır.
CREATE TABLE process_step (
    id                  BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    process_instance_id VARCHAR(36)  NOT NULL,
    process_id          VARCHAR(50)  NOT NULL,
    node_id             VARCHAR(50)  NOT NULL,
    name                VARCHAR(100) NOT NULL,
    role                VARCHAR(20),
    entered_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    completed_at        TIMESTAMPTZ,
    completed_by        BIGINT       REFERENCES app_user(id),
    result              VARCHAR(20)
);
CREATE INDEX ix_process_step_instance ON process_step (process_instance_id, id);

-- jBPM 10 süreç kimliği UUID'dir; sütun bugüne kadar hep boştu.
ALTER TABLE inbox_document ALTER COLUMN process_instance_id TYPE VARCHAR(36) USING process_instance_id::text;

ALTER TABLE email_message DROP CONSTRAINT email_message_kind_check;
ALTER TABLE email_message ADD CONSTRAINT email_message_kind_check
    CHECK (kind IN ('APPROVAL_REQUEST','APPROVAL_RESULT','DEADLINE','DAILY_SUMMARY','INVOICE','STATEMENT','DUE_REMINDER','TEST'));
