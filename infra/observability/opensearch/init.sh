#!/bin/sh
# OpenSearch indeks şablonları, Dashboards indeks desenleri ve işletim panosu (tek seferlik, tekrar çalıştırılabilir).
set -eu

echo "OpenSearch bekleniyor: $OPENSEARCH_URL"
until curl -sf "$OPENSEARCH_URL/_cluster/health" > /dev/null; do sleep 3; done

for t in erp-logs erp-metrics; do
  curl -sf -X PUT "$OPENSEARCH_URL/_index_template/$t" -H 'Content-Type: application/json' \
       --data-binary "@/init/$t-template.json" > /dev/null
  echo "Şablon yüklendi: $t"
done

echo "Dashboards bekleniyor: $DASHBOARDS_URL"
i=0
until curl -sf "$DASHBOARDS_URL/api/status" > /dev/null; do
  i=$((i + 1))
  if [ "$i" -gt 60 ]; then echo "Dashboards hazır olmadı; indeks desenleri ve pano atlandı"; exit 0; fi
  sleep 5
done

# İndeks desenleri, grafikler ve pano (Dashboards'un dışa aktarma biçimi: satır başına bir nesne). Her çalıştırmada
# dosyadaki hâline döner. Yüklenemezse yalnızca uyarılır: Data Prepper bu betiğin başarıyla bitmesini bekler, log akışı durmasın.
result=$(curl -s -X POST "$DASHBOARDS_URL/api/saved_objects/_import?overwrite=true" \
     -H 'osd-xsrf: true' -F 'file=@/init/dashboards.ndjson' || true)
case "$result" in
  *'"success":true'*) echo "İşletim panosu yüklendi (Dashboards → Dashboards → SAÜ ERP — İşletim panosu)" ;;
  *) echo "UYARI: pano yüklenemedi: $result" ;;
esac

curl -s -X POST "$DASHBOARDS_URL/api/opensearch-dashboards/settings" -H 'osd-xsrf: true' \
     -H 'Content-Type: application/json' -d '{"changes":{"defaultIndex":"erp-logs"}}' > /dev/null
echo "Hazır."
