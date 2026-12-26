-- Sprint 23: gönderim sonucunun izlenmesi (ENT-01, ENT-02)

ALTER TABLE einvoice_submission ADD COLUMN checked_at TIMESTAMPTZ;
COMMENT ON COLUMN einvoice_submission.checked_at IS 'Durumun entegratörden son sorgulandığı an';
COMMENT ON COLUMN einvoice_submission.status IS 'PENDING: gönderildi ama yanıt gelmedi, sonuç belirsiz. Yeniden göndermeden önce sorgulanır (ENT-02)';

-- Bir faturanın sonucu belirsiz en çok bir gönderimi olabilir; iki kişi aynı anda gönderse de ikincisi durur
CREATE UNIQUE INDEX ux_submission_pending ON einvoice_submission(invoice_id) WHERE status = 'PENDING';

INSERT INTO app_parameter (key, description, group_name, label, value_type, min_value, max_value, sort_no) VALUES
    ('invoice.deliveryWarnHours', 'Gönderilen fatura bu sürede alıcıya ulaşmazsa Bugün Masası''na düşer (ENT-01)', 'Fatura', 'Geç ulaşan fatura uyarısı (saat)', 'INTEGER', 1, 240, 46);
INSERT INTO app_parameter_history (parameter_key, value, valid_from, note) VALUES
    ('invoice.deliveryWarnHours', '24', DATE '2000-01-01', 'Başlangıç değeri');

-- Entegratör simülatörünün kendi defteri. ERP kodu bu tabloyu okumaz; gerçek entegratöre geçince silinebilir.
CREATE TABLE mock_integrator_document (
    ettn          UUID PRIMARY KEY,
    envelope_id   UUID        NOT NULL,
    receiver_tax_id VARCHAR(11) NOT NULL,
    received      BOOLEAN     NOT NULL,
    deliveries    INT         NOT NULL DEFAULT 0,
    deliver_at    TIMESTAMPTZ NOT NULL
);
COMMENT ON TABLE mock_integrator_document IS 'Sahte entegratöre ulaşan belgeler. received=false: istek yolda kayboldu. deliveries: alıcıya kaç kez iletildiği (1 olmalı)';

-- Güncellemeden önce gönderilmiş, henüz ulaşmamış faturalar
INSERT INTO mock_integrator_document (ettn, envelope_id, receiver_tax_id, received, deliveries, deliver_at)
SELECT i.ettn, s.envelope_id, p.tax_id, TRUE, 1, now()
FROM invoice i JOIN party p ON p.id = i.party_id
JOIN einvoice_submission s ON s.invoice_id = i.id AND s.status = 'SUCCESS' AND s.envelope_id IS NOT NULL
WHERE i.direction = 'SALES' AND i.status = 'SENT'
ON CONFLICT (ettn) DO NOTHING;
