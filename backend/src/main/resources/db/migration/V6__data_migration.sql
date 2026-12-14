-- Sprint 9: veri geçişi (GEC-01..06). Aktarılan ana kayıtlar ve açılış hareketleri paket numarasıyla işaretlenir;
-- geri alma bu işaret üzerinden yapılır.
ALTER TABLE party             ADD COLUMN migration_batch_id BIGINT REFERENCES migration_batch(id);
ALTER TABLE product           ADD COLUMN migration_batch_id BIGINT REFERENCES migration_batch(id);
ALTER TABLE treasury_movement ADD COLUMN migration_batch_id BIGINT REFERENCES migration_batch(id);

CREATE INDEX ix_party_migration     ON party(migration_batch_id)             WHERE migration_batch_id IS NOT NULL;
CREATE INDEX ix_product_migration   ON product(migration_batch_id)           WHERE migration_batch_id IS NOT NULL;
CREATE INDEX ix_party_txn_migration ON party_transaction(migration_batch_id) WHERE migration_batch_id IS NOT NULL;
CREATE INDEX ix_stock_mov_migration ON stock_movement(migration_batch_id)    WHERE migration_batch_id IS NOT NULL;
CREATE INDEX ix_treasury_migration  ON treasury_movement(migration_batch_id) WHERE migration_batch_id IS NOT NULL;
CREATE INDEX ix_migration_batch_sha ON migration_batch(file_sha256);

ALTER TABLE migration_batch
    ADD COLUMN failure_message VARCHAR(500),
    ADD COLUMN rolled_back_at  TIMESTAMPTZ,
    ADD COLUMN rolled_back_by  BIGINT REFERENCES app_user(id);
