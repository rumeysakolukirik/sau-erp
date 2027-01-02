#!/usr/bin/env bash
# Uçtan uca gözlemlenebilirlik doğrulaması (CI ve yerel):
#   1) API'ye bilinen bir W3C trace id ile istek atılır
#   2) Aynı trace id'li log satırı Kafka → Data Prepper üzerinden OpenSearch erp-logs-* indeksine ulaşmalı
#   3) Aynı trace id'li span OTel Collector → Data Prepper üzerinden otel-v1-apm-span-* indeksine ulaşmalı
#   4) Metrikler erp-metrics-* indeksine yazılmalı
#   5) İşletim panosu yüklenmiş olmalı; grafiklerin ve aramaların kullandığı her alan indekste bulunmalı
# Kullanım: docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d --build
#           infra/ci/verify-observability.sh
set -euo pipefail

API=${API_URL:-http://localhost:8080}
KC=${KC_URL:-http://localhost:8180}
OS=${OPENSEARCH_URL:-http://localhost:9200}
OSD=${DASHBOARDS_URL:-http://localhost:5601}

wait_for() {  # url açıklama deneme
  for i in $(seq 1 "$3"); do
    if curl -sf "$1" > /dev/null; then echo "OK  $2"; return 0; fi
    sleep 5
  done
  echo "HATA: $2 hazır olmadı ($1)"; return 1
}

wait_for "$API/actuator/health" "backend" 120
wait_for "$OS/_cluster/health" "OpenSearch" 36

TOKEN=$(curl -s -X POST "$KC/realms/erp/protocol/openid-connect/token" \
  -d grant_type=password -d client_id=erp-ci -d client_secret=erp-ci-secret \
  -d username=satis --data-urlencode 'password=Sifre123!' | python3 -c 'import sys,json; print(json.load(sys.stdin)["access_token"])')

TRACE_ID=$(python3 -c 'import secrets; print(secrets.token_hex(16))')
echo "Trace id: $TRACE_ID"
RESPONSE=$(curl -s -D - -H "Authorization: Bearer $TOKEN" \
  -H "traceparent: 00-$TRACE_ID-$(python3 -c 'import secrets; print(secrets.token_hex(8))')-01" \
  "$API/api/v1/me")
echo "$RESPONSE" | grep -qi "x-trace-id: $TRACE_ID" || { echo "HATA: yanıtta X-Trace-Id yok"; echo "$RESPONSE"; exit 1; }
echo "OK  API yanıtı X-Trace-Id: $TRACE_ID"

count() {  # indeks sorgu
  curl -s "$OS/$1/_count" -H 'Content-Type: application/json' -d "$2" \
    | python3 -c 'import sys,json; print(json.load(sys.stdin).get("count", 0))' 2>/dev/null || echo 0
}

poll() {  # açıklama indeks sorgu
  for i in $(seq 1 48); do
    n=$(count "$2" "$3")
    if [ "${n:-0}" -gt 0 ]; then echo "OK  $1 ($n belge)"; return 0; fi
    sleep 5
  done
  echo "HATA: $1 OpenSearch'e ulaşmadı"; return 1
}

poll "log satırı (Kafka → OpenSearch)" "erp-logs-*" "{\"query\":{\"term\":{\"trace.id\":\"$TRACE_ID\"}}}"
poll "trace span (OTel → OpenSearch)" "otel-v1-apm-span-*" "{\"query\":{\"term\":{\"traceId\":\"$TRACE_ID\"}}}"
poll "metrikler (OTel → OpenSearch)" "erp-metrics-*" '{"query":{"match_all":{}}}'

wait_for "$OSD/api/saved_objects/dashboard/erp-isletim" "işletim panosu yüklendi" 60
python3 - "$OSD" "$OS" <<'PY'
import json, re, sys, urllib.parse, urllib.request
osd, opensearch = sys.argv[1:]

def get(url):
    with urllib.request.urlopen(url, timeout=30) as r:
        return json.load(r)

def saved(ref):
    return get(f"{osd}/api/saved_objects/{ref['type']}/{ref['id']}")

errors = []
panels = saved({"type": "dashboard", "id": "erp-isletim"})["references"]
if not panels:
    errors.append("panoda hiç grafik yok")
for ref in panels:
    panel = saved(ref)
    attributes = panel["attributes"]
    index = saved(panel["references"][0])["attributes"]["title"]
    query = json.loads(attributes["kibanaSavedObjectMeta"]["searchSourceJSON"])["query"]["query"]
    fields = set(re.findall(r"([\w.@]+) :", query)) | set(attributes.get("columns", []))
    for agg in json.loads(attributes.get("visState", "{}")).get("aggs", []):
        fields |= {agg["params"]["field"]} if "field" in agg["params"] else set()
    wanted = urllib.parse.quote(",".join(sorted(fields)))
    known = get(f"{opensearch}/{index}/_field_caps?fields={wanted}")["fields"]
    missing = sorted(fields - known.keys())
    if missing:
        errors.append(f"{attributes['title']}: {index} indeksinde alan yok: {', '.join(missing)}")
    else:
        print(f"OK  pano: {attributes['title']} ({index}: {', '.join(sorted(fields))})")
if errors:
    sys.exit("HATA pano: " + "; ".join(errors))
PY

echo
echo "Örnek log kaydı:"
curl -s "$OS/erp-logs-*/_search?size=1" -H 'Content-Type: application/json' \
  -d "{\"query\":{\"term\":{\"trace.id\":\"$TRACE_ID\"}}}" | python3 -c '
import sys, json
hit = json.load(sys.stdin)["hits"]["hits"][0]["_source"]
print(json.dumps({k: hit.get(k) for k in ["@timestamp", "log.level", "message", "service.name", "trace.id", "span.id"]}, ensure_ascii=False, indent=2))'
echo "Gözlemlenebilirlik kontrolleri başarılı."
