-- Günlük iyileştirme 2026-12-21: sık çalışan sorgular için eksik indeksler.
-- Mevcut ix_stock_mov_product_wh (product_id, warehouse_id, ...) ürünle başladığı için yalnızca depo ile
-- süzülen sorgularda kullanılamıyor; irsaliye/fatura iptalindeki ters kayıt aramaları da indekssizdi.

-- Depo bazında hareket geçmişi (GET /stock/movements?warehouseId=..., en yeni önce) ve depo stok listesi
CREATE INDEX IF NOT EXISTS ix_stock_mov_wh_date ON stock_movement(warehouse_id, movement_date DESC, id DESC);

-- İrsaliye iptali: findByDespatchLineIdInAndReversalOfIdIsNull
CREATE INDEX IF NOT EXISTS ix_stock_mov_despatch_line ON stock_movement(despatch_line_id)
    WHERE despatch_line_id IS NOT NULL;

-- Fatura iptali: findByInvoiceLineIdInAndReversalOfIdIsNull
CREATE INDEX IF NOT EXISTS ix_stock_mov_invoice_line ON stock_movement(invoice_line_id)
    WHERE invoice_line_id IS NOT NULL;

-- İrsaliye listesi: ORDER BY despatch_date DESC, id DESC (sayfalı)
CREATE INDEX IF NOT EXISTS ix_despatch_date ON despatch(despatch_date DESC, id DESC);
