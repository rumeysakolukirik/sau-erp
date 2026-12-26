-- Sprint 32: gelen ticari faturaya verilen kabul/ret yanıtının gönderim kuyruğu (ENT-03)

CREATE TABLE inbox_response (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    inbox_document_id BIGINT      NOT NULL UNIQUE REFERENCES inbox_document(id),
    ettn              UUID        NOT NULL,
    accepted          BOOLEAN     NOT NULL,
    reason            VARCHAR(500),
    status            VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SENT','FAILED')),
    attempts          INT         NOT NULL DEFAULT 0,
    next_attempt_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    response_code     VARCHAR(20),
    response_message  VARCHAR(1000),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    sent_at           TIMESTAMPTZ
);
COMMENT ON TABLE inbox_response IS 'Kararla aynı işlemde yazılır, kayıt kesinleşince entegratöre gönderilir. Belge başına tek yanıt olur (UNIQUE)';
COMMENT ON COLUMN inbox_response.status IS 'PENDING: gönderilecek veya yeniden denenecek. FAILED: entegratör geri çevirdi, kullanıcı yeniden göndermeli';
COMMENT ON COLUMN inbox_response.next_attempt_at IS 'Gönderim sırasında ileri alınır; uygulama yarıda kapanırsa yanıt bu andan sonra yeniden denenir';

CREATE INDEX ix_inbox_response_open ON inbox_response(next_attempt_at) WHERE status = 'PENDING';

-- Sahte entegratörün kendi defteri (V14'teki mock_integrator_document gibi). ERP kodu bu tabloyu okumaz.
CREATE TABLE mock_integrator_response (
    ettn       UUID PRIMARY KEY,
    accepted   BOOLEAN NOT NULL,
    reason     VARCHAR(500),
    deliveries INT     NOT NULL DEFAULT 1
);
COMMENT ON TABLE mock_integrator_response IS 'Sahte entegratöre ulaşan kabul/ret yanıtları. deliveries: karşı tarafa kaç kez iletildiği (1 olmalı)';
