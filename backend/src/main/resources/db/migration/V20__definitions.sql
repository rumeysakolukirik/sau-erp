-- Sprint 36: Tanımlar ekranı (TAN-01, TAN-02, TAN-03).

-- Şirket bilgisi değişince eski satır güncellenmez, yeni sürüm eklenir. Geçerli sürüm, en son eklenendir.
ALTER TABLE company
    ADD COLUMN replaces_id BIGINT REFERENCES company(id),
    ADD COLUMN created_by  BIGINT REFERENCES app_user(id),
    -- Aynı sürümün yerine iki kayıt geçemez: aynı anda yapılan iki değişiklikten yalnızca biri yazılır
    ADD CONSTRAINT uq_company_replaces UNIQUE (replaces_id);
COMMENT ON TABLE company IS 'Faturayı düzenleyen şirketin bilgi sürümleri. Satır değiştirilmez; geçerli olan en son satırdır.';

-- Belge, düzenlendiği andaki şirket bilgisine bağlanır; eski belgelerin çıktısı sonradan değişmez.
ALTER TABLE invoice         ADD COLUMN company_id BIGINT REFERENCES company(id);
ALTER TABLE branch_transfer ADD COLUMN company_id BIGINT REFERENCES company(id);

UPDATE invoice SET company_id = (SELECT max(id) FROM company) WHERE direction = 'SALES' AND ettn IS NOT NULL;
UPDATE branch_transfer SET company_id = (SELECT max(id) FROM company) WHERE transfer_no IS NOT NULL;

ALTER TABLE invoice ADD CONSTRAINT ck_invoice_company
    CHECK (direction <> 'SALES' OR ettn IS NULL OR company_id IS NOT NULL);
ALTER TABLE branch_transfer ADD CONSTRAINT ck_transfer_company
    CHECK (transfer_no IS NULL OR company_id IS NOT NULL);

ALTER TABLE unit
    ADD COLUMN is_active BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN version   INTEGER NOT NULL DEFAULT 0;
ALTER TABLE vat_rate
    ADD COLUMN version   INTEGER NOT NULL DEFAULT 0;
