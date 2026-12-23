# Depo hareket geçmişi ve iptal işlemleri için veritabanı indeksleri

**Bir** depo sorumlusu **olarak**, depo bazında hareket geçmişinin ve irsaliye/fatura iptallerinin veri büyüdükçe
yavaşlamamasını **istiyorum**, **böylece** yıl sonunda binlerce hareket biriktiğinde de ekranlar ve iptaller hızlı kalsın.

Rotasyon: (d) performans.

## Kabul kriterleri
1. Yeni Flyway dosyası `V7__query_indexes.sql` eklenir; mevcut V1–V6 dosyaları değişmez.
2. `GET /api/v1/stock/movements?warehouseId=…` sorgusu (depo + tarihe göre azalan sıralı, sayfalı) için uygun indeks
   bulunur: planlayıcı `ix_stock_mov_wh_date` indeksini kullanabilir.
3. İrsaliye iptalindeki (`despatch_line_id`) ve fatura iptalindeki (`invoice_line_id`) ters kayıt aramaları tüm
   `stock_movement` tablosunu taramaz; kısmi indeksler (`… IS NOT NULL`) kullanılır.
4. İrsaliye listesinin varsayılan sıralaması (`despatch_date DESC, id DESC`) `ix_despatch_date` indeksiyle yapılabilir.
5. `QueryIndexIntegrationTest` indekslerin varlığını ve sorgu planlarında kullanıldığını gerçek PostgreSQL üzerinde doğrular.

## Teknik notlar
- Mevcut `ix_stock_mov_product_wh (product_id, warehouse_id, movement_date)` ürünle başlıyor. B-tree indeks en
  soldaki sütundan itibaren kullanılabildiği için yalnızca `warehouse_id` ile yapılan sorgularda işe yaramıyordu
  (PostgreSQL 16'da "skip scan" yok).
- İptal aramaları için **kısmi indeks** (`WHERE despatch_line_id IS NOT NULL`) seçildi. Hareketlerin çoğu irsaliyesiz
  ya da faturasız olduğundan indeks küçük kalıyor. `despatch_line_id = ?` koşulu "NULL değil" şartını içerdiği
  için planlayıcı bu indeksi kullanabiliyor.
- Testte veri az olduğundan planlayıcı normalde tablo taramasını seçer. Bu yüzden aynı bağlantıda geçici olarak
  `SET enable_seqscan = off` yapılıp `EXPLAIN` çıktısına bakılıyor; test "uygun indeks var mı" sorusunu sınıyor.
- Yazma maliyeti: her stok hareketi 3 indekse daha yazılıyor. Bu, okuma ağırlıklı bir ERP için kabul edilebilir.
- Uygulama kodu değişmedi; yalnızca şema ve test eklendi.

## Sunumda nasıl anlatılır
"Depo hareket ekranı ve iptal işlemleri, `stock_movement` tablosunu baştan sona tarıyordu. Mevcut indeks ürünle
başladığı için depo sorgusunda kullanılamıyordu. Sorgulara bakıp eksik dört indeksi Flyway ile ekledik ve
`EXPLAIN` ile planlayıcının bunları gerçekten kullandığını otomatik testte kanıtladık."
