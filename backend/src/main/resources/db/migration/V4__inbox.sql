-- Sprint 6: fatura kabul (gelen kutusu)

-- Mükerrer kontrolü (BR-12) ve cari eşleştirme sorguları için
CREATE INDEX IF NOT EXISTS ix_inbox_party_invoice ON inbox_document(party_id, invoice_no);
CREATE INDEX IF NOT EXISTS ix_inbox_deadline ON inbox_document(response_deadline) WHERE status IN ('NEW','IN_REVIEW','PENDING_APPROVAL');
CREATE INDEX IF NOT EXISTS ix_invoice_inbox ON invoice(inbox_document_id) WHERE inbox_document_id IS NOT NULL;

-- Onay işi kimin üzerinde (durum makinesi; jBPM'e geçilirse görev bilgisi süreç motorunda tutulur)
ALTER TABLE inbox_document ADD COLUMN approval_requested_by BIGINT REFERENCES app_user(id);
ALTER TABLE inbox_document ADD COLUMN approval_requested_at TIMESTAMPTZ;

INSERT INTO app_parameter (key, value, description) VALUES
    ('inbox.dueSoonDays', '2', 'Ticari fatura yanıt süresinin dolmasına bu kadar gün kala uyarı'),
    ('inbox.despatchMatchDays', '7', 'Gelen fatura ile alış irsaliyesi eşleştirmesinde tarih toleransı (gün)');
