-- Sprint 25: dövizli kapamada kur farkı (BR-27).
ALTER TABLE party_transaction DROP CONSTRAINT party_transaction_source_type_check;
ALTER TABLE party_transaction ADD CONSTRAINT party_transaction_source_type_check
    CHECK (source_type IN ('SALES_INVOICE','PURCHASE_INVOICE','SALES_RETURN','PURCHASE_RETURN','COLLECTION','PAYMENT',
                           'CHEQUE','OPENING','ADJUSTMENT','EXCHANGE_DIFFERENCE','REVERSAL'));

CREATE TABLE exchange_difference (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payment_id            BIGINT        NOT NULL REFERENCES payment(id),
    invoice_id            BIGINT        NOT NULL REFERENCES invoice(id),
    party_transaction_id  BIGINT        NOT NULL REFERENCES party_transaction(id),
    amount                NUMERIC(18,2) NOT NULL CHECK (amount > 0),
    invoice_rate          NUMERIC(18,6) NOT NULL,
    payment_rate          NUMERIC(18,6) NOT NULL,
    difference_try        NUMERIC(18,2) NOT NULL CHECK (difference_try <> 0),
    decision              VARCHAR(12)   NOT NULL DEFAULT 'PENDING' CHECK (decision IN ('PENDING','INVOICE','NO_INVOICE')),
    decision_note         VARCHAR(300),
    decided_at            TIMESTAMPTZ,
    decided_by            BIGINT        REFERENCES app_user(id),
    cancelled_at          TIMESTAMPTZ,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CHECK ((decision = 'PENDING') = (decided_at IS NULL))
);
COMMENT ON TABLE exchange_difference IS 'Dövizli faturanın farklı kurdan kapanmasıyla doğan TL fark (BR-27). Kapama kalkınca cancelled_at dolar, satır silinmez.';
COMMENT ON COLUMN exchange_difference.difference_try IS 'Artı: lehimize (cariye borç). Eksi: aleyhimize (cariye alacak).';
CREATE INDEX ix_exchange_difference_payment ON exchange_difference(payment_id);
CREATE INDEX ix_exchange_difference_pending ON exchange_difference(created_at) WHERE decision = 'PENDING' AND cancelled_at IS NULL;
