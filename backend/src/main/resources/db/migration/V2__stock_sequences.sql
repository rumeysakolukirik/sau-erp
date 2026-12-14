-- Sprint 4: satış (çıkış) irsaliyesi numaraları için sayaç.
-- Numara biçimi uygulamada üretilir: IRS + yıl + 9 hane (ör. IRS2027000000001).
CREATE SEQUENCE despatch_out_no_seq START WITH 1 INCREMENT BY 1;

-- Stok raporları ve negatif stok kontrolü için ürün+depo bazlı toplama
CREATE INDEX IF NOT EXISTS ix_stock_mov_product_wh_qty ON stock_movement(product_id, warehouse_id) INCLUDE (quantity);
