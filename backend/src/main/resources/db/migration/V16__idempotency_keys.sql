-- Sprint 28: aynı kaydetme isteği iki kez gelirse ikinci kayıt oluşmasın (Idempotency-Key başlığı).
CREATE TABLE idempotency_key (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    idempotency_key  VARCHAR(100) NOT NULL UNIQUE,
    operation        VARCHAR(100) NOT NULL,
    request_hash     CHAR(64)     NOT NULL,
    response_status  SMALLINT     NOT NULL,
    resource_id      BIGINT,
    created_by       BIGINT       REFERENCES app_user(id),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE idempotency_key IS 'Sonuçlanmış kaydetme istekleri. Satır, oluşturduğu kayıtla aynı transaction''da yazılır; kayıt geri alınırsa anahtar da serbest kalır.';
COMMENT ON COLUMN idempotency_key.operation IS 'Metot ve uç nokta, ör. POST /api/v1/payments';
COMMENT ON COLUMN idempotency_key.request_hash IS 'İstek gövdesinin SHA-256 özeti: aynı anahtarın farklı bilgiyle kullanıldığını yakalar.';
COMMENT ON COLUMN idempotency_key.resource_id IS 'Oluşan kaydın kimliği (ör. payment.id). Yanıt gövdesi saklanmaz, kayıttan yeniden okunur.';
