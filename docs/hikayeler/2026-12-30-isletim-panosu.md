# OpenSearch Dashboards'ta hazır işletim panosu

**Bir** sistem yöneticisi **olarak**, uygulamanın yükünü, yavaş uç noktaları ve hataları tek ekranda hazır görmek **istiyorum**,
**böylece** bir sorun bildirildiğinde sorgu yazmadan nereye bakacağımı bilirim.

## Kabul kriterleri
1. Gözlemlenebilirlik katmanı ilk kez açıldığında pano elle bir şey yapılmadan hazırdır.
2. Panoda HTTP durum koduna göre istek sayısı, seviyeye göre log satırları, en yavaş uç noktalar (p95), en çok süre alan SQL sorguları, uyarı ve
   hata satırları vardır.
3. Hata satırında `trace.id` görünür; aynı numara arayüzdeki "İz no"dur.
4. Pano yüklenemezse log ve trace akışı durmaz, yalnızca uyarı yazılır.
5. CI, panonun yüklendiğini ve grafiklerin kullandığı her alanın gerçek verideki indekslerde bulunduğunu denetler.

## Teknik notlar
- Pano, grafikler ve indeks desenleri `infra/observability/opensearch/dashboards.ndjson` dosyasındadır; `opensearch-init`
  servisi yükler. Dosya her açılışta yeniden yüklenir: panoda yapılan değişiklik kalıcı olsun isteniyorsa kopyası alınır veya
  Dashboards → Saved objects → Export çıktısı bu dosyaya konur.
- Süreler trace'lerden (span) okunur; uygulama koduna dokunulmadı.
- SQL sorguları tablosu uygulama açılışındaki Flyway sorgularını da sayar; açılıştan hemen sonra listenin başında onlar görünür.
- Denetim: `infra/ci/verify-observability.sh`.

## Sunumda nasıl anlatılır
"Log ve izleri toplamak tek başına yetmez, birinin bakabileceği bir ekran gerekir. Bu pano kod olarak depoda duruyor; sistemi kuran
herkes aynı ekranı görüyor. Yavaş bir uç nokta görürsek hemen yanındaki tablodan süreyi hangi sorgunun aldığını buluyoruz."
