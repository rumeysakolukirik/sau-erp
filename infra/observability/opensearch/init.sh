#!/bin/sh
# OpenSearch indeks şablonları ve Dashboards indeks desenleri (tek seferlik, tekrar çalıştırılabilir).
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
  if [ "$i" -gt 60 ]; then echo "Dashboards hazır olmadı; indeks desenleri atlandı"; exit 0; fi
  sleep 5
done

pattern() {
  curl -s -X POST "$DASHBOARDS_URL/api/saved_objects/index-pattern/$1?overwrite=true" \
       -H 'osd-xsrf: true' -H 'Content-Type: application/json' \
       -d "{\"attributes\":{\"title\":\"$2\",\"timeFieldName\":\"$3\"}}" > /dev/null
  echo "İndeks deseni: $2"
}
pattern erp-logs "erp-logs-*" "@timestamp"
pattern erp-metrics "erp-metrics-*" "time"
pattern erp-traces "otel-v1-apm-span-*" "startTime"

curl -s -X POST "$DASHBOARDS_URL/api/opensearch-dashboards/settings" -H 'osd-xsrf: true' \
     -H 'Content-Type: application/json' -d '{"changes":{"defaultIndex":"erp-logs"}}' > /dev/null
echo "Hazır."
