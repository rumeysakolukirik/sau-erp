#!/usr/bin/env bash
# Backend güncellenirken kullanıcının isteği düşüyor mu? (docs/05: "kesintisiz güncelleme")
# Kümede çalışan backend yeniden başlatılır; bu sırada ingress üzerinden sürekli istek atılır. Token'sız istek her zaman 401
# almalıdır; 502/503/504 veya bağlantı hatası (000) bir isteğin kapanan kopyaya gittiğini gösterir.
# Kullanım: infra/ci/verify-k8s-rollout.sh   (verify-k8s.sh ile kurulmuş küme)
set -euo pipefail
NS=erp
CODES=$(mktemp)
STOP=$(mktemp -u)

probe() {
  while [ ! -e "$STOP" ]; do
    curl -s -o /dev/null -m 10 -w '%{http_code}\n' -H "Host: erp.localtest.me" http://localhost/api/v1/definitions/currencies >> "$CODES" || true
  done
}
for _ in 1 2 3 4; do probe & done

kubectl -n $NS rollout restart deployment/backend
kubectl -n $NS rollout status deployment/backend --timeout=600s || { touch "$STOP"; exit 1; }
sleep 15          # Son eski kopyanın kapanışı da ölçülsün
touch "$STOP"
wait

echo "Yanıt kodları (adet, kod):"
sort "$CODES" | uniq -c
total=$(wc -l < "$CODES")
failed=$(grep -vc '^401$' "$CODES" || true)
if [ "$total" -lt 100 ]; then echo "HATA: yalnızca $total istek atılabildi"; exit 1; fi
if [ "$failed" -gt 0 ]; then echo "HATA: güncelleme sırasında $total isteğin $failed tanesi düştü"; exit 1; fi
echo "OK  güncelleme sırasında $total isteğin hiçbiri düşmedi"
