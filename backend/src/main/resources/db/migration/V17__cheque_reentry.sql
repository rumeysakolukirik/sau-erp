-- Sprint 30: iade edilmiş veya fişi iptal edilmiş çek artık elimizde değildir; aynı seri numarası yeniden girilebilir.
DROP INDEX ux_cheque_received_serial;
CREATE UNIQUE INDEX ux_cheque_received_serial
    ON cheque(kind, coalesce(bank_name, ''), serial_no) WHERE direction = 'RECEIVED' AND status <> 'RETURNED';

-- Cirosu iptal edilip portföye dönen çekte eski tedarikçi kalmasın.
UPDATE cheque SET current_holder_party_id = NULL WHERE status = 'PORTFOLIO';
