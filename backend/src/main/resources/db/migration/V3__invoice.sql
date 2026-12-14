-- Sprint 5: satış faturası

-- İade faturası satırının hangi satış satırına ait olduğu (FKS-09; iade miktarı orijinali aşamaz)
ALTER TABLE invoice_line ADD COLUMN original_line_id BIGINT REFERENCES invoice_line(id);
CREATE INDEX ix_invoice_line_original ON invoice_line(original_line_id) WHERE original_line_id IS NOT NULL;
CREATE INDEX ix_invoice_line_despatch ON invoice_line(despatch_line_id) WHERE despatch_line_id IS NOT NULL;

-- Faturayı düzenleyen şirket (UBL AccountingSupplierParty). Geliştirme/demo bilgileridir; kurulumda güncellenir.
INSERT INTO company (title, tax_id, tax_office, address, city, district, phone, email, e_invoice_alias)
VALUES ('SAÜ ERP Demo Ticaret A.Ş.', '1111111114', 'Sakarya', 'Esentepe Kampüsü', 'Sakarya', 'Serdivan',
        '0264 000 00 00', 'fatura@sauerp.local', 'urn:mail:defaultgb@sauerp.mock');

INSERT INTO app_parameter (key, value, description) VALUES
    ('invoice.prefix.E_INVOICE', 'ERP', 'e-Fatura numara seri öneki (3 karakter)'),
    ('invoice.prefix.E_ARCHIVE', 'EAR', 'e-Arşiv numara seri öneki (3 karakter)'),
    ('invoice.defaultProfile',   'TEMELFATURA', 'e-Fatura varsayılan senaryosu (TEMELFATURA / TICARIFATURA)');
