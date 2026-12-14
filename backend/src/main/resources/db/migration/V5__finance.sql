-- Sprint 7: finans (kasa, banka, tahsilat, ödeme, çek/senet, fatura kapama)

-- Tahsilat ve ödeme fiş numaraları: THS/ODM + yıl + 9 hane
CREATE SEQUENCE payment_collection_no_seq START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE payment_payment_no_seq START WITH 1 INCREMENT BY 1;

CREATE INDEX IF NOT EXISTS ix_cheque_party ON cheque(party_id);
CREATE INDEX IF NOT EXISTS ix_allocation_payment ON payment_allocation(payment_id);
CREATE INDEX IF NOT EXISTS ix_treasury_movement_payment ON treasury_movement(payment_id) WHERE payment_id IS NOT NULL;

-- Aynı bankanın aynı seri numaralı alınan çeki iki kez portföye giremez
CREATE UNIQUE INDEX IF NOT EXISTS ux_cheque_received_serial
    ON cheque(kind, coalesce(bank_name, ''), serial_no) WHERE direction = 'RECEIVED';

-- Mutabakat yanıtını kim girdi
ALTER TABLE reconciliation ADD COLUMN responded_by BIGINT REFERENCES app_user(id);
