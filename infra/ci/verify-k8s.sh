#!/usr/bin/env bash
# Kubernetes kurulumunu doğrular (CI'da kind kümesinde; yerelde de çalışır):
#   - manifestler kustomize ile üretilir ve kubeconform ile şemaya göre doğrulanır
#   - imajlar kümeye yüklenir, her şey uygulanır, tüm rollout'lar hazır olmalı
#   - ingress üzerinden: web sayfası, Keycloak OIDC keşfi, backend sağlık, yetkisiz API (401) ve büyük dosya yükleme
# Kullanım: KIND_CLUSTER=erp infra/ci/verify-k8s.sh   (kind + ingress-nginx kurulu küme)
set -euo pipefail
CLUSTER=${KIND_CLUSTER:-erp}
NS=erp

echo "== Manifestler"
kubectl kustomize --load-restrictor LoadRestrictionsNone k8s > /tmp/erp-k8s.yaml
grep -c '^kind:' /tmp/erp-k8s.yaml | xargs echo "kaynak sayısı:"
if command -v kubeconform > /dev/null; then
  kubeconform -strict -summary /tmp/erp-k8s.yaml
fi

echo "== İmajlar kümeye yükleniyor"
kind load docker-image erp-backend:latest erp-frontend:latest --name "$CLUSTER"

echo "== Uygulanıyor"
kubectl apply -f /tmp/erp-k8s.yaml
for kind_name in statefulset/postgres deployment/openldap deployment/keycloak deployment/backend deployment/frontend; do
  echo "-- $kind_name"
  kubectl -n $NS rollout status "$kind_name" --timeout=600s
done
kubectl -n $NS get pods -o wide

echo "== Ingress üzerinden duman testi"
check() {   # check <açıklama> <host> <yol> <beklenen-http-kodu> [içerik]
  for i in $(seq 1 30); do
    code=$(curl -s -o /tmp/body -w '%{http_code}' -H "Host: $2" "http://localhost$3" || true)
    if [ "$code" = "$4" ] && { [ -z "${5:-}" ] || grep -q "$5" /tmp/body; }; then
      echo "OK  $1 ($code)"; return 0
    fi
    sleep 4
  done
  echo "HATA: $1 — son kod $code"; head -c 400 /tmp/body; echo; exit 1
}
check "web sayfası"            erp.localtest.me          /                                          200 '<div id="root">'
check "API token istiyor"     erp.localtest.me          /api/v1/definitions/currencies             401
check "Keycloak OIDC keşfi"    keycloak.erp.localtest.me /realms/erp/.well-known/openid-configuration 200 'keycloak.erp.localtest.me/realms/erp'

# Web arayüzü güvenlik başlıkları (frontend/nginx.conf). React Router yolu da index.html ile aynı başlıkları almalı.
for path in / /cari/1; do
  headers=$(curl -s -D - -o /dev/null -H "Host: erp.localtest.me" "http://localhost$path" | tr -d '\r')
  for h in 'X-Frame-Options: SAMEORIGIN' 'X-Content-Type-Options: nosniff' \
           'Referrer-Policy: strict-origin-when-cross-origin' "Content-Security-Policy: frame-ancestors 'self'"; do
    echo "$headers" | grep -qi "^$h" || { echo "HATA: $path yanıtında '$h' başlığı yok"; echo "$headers"; exit 1; }
  done
  if echo "$headers" | grep -qiE '^Server: nginx/[0-9]'; then
    echo "HATA: $path yanıtı nginx sürümünü gösteriyor"; exit 1
  fi
done
echo "OK  web arayüzü güvenlik başlıkları"
# Yanıt önce değişkene alınır: "kubectl ... | grep -q" yazılınca grep erken kapanıp kubectl'i hataya düşürebiliyor; "&&" ile
# biten satırda da set -e çalışmadığı için kontrol başarısız olsa bile betik yeşil bitiyordu.
readiness=$(kubectl -n $NS exec deploy/backend -c backend -- bash -c 'exec 3<>/dev/tcp/localhost/8080 && printf "GET /actuator/health/readiness HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n" >&3 && cat <&3')
case "$readiness" in
  *'"UP"'*) echo "OK  backend hazır (readiness UP, Flyway migration'ları uygulandı)" ;;
  *) echo "HATA: backend hazır değil"; echo "$readiness"; exit 1 ;;
esac

# Büyük dosya, tarayıcıyla aynı yoldan yüklenir: ingress → nginx → backend. Her katmanın kendi boyut sınırı vardır.
token=$(curl -s -H "Host: keycloak.erp.localtest.me" http://localhost/realms/erp/protocol/openid-connect/token \
  -d grant_type=password -d client_id=erp-ci -d client_secret=erp-ci-secret -d username=muhasebe \
  --data-urlencode 'password=Sifre123!' | python3 -c 'import sys,json; print(json.load(sys.stdin)["access_token"])')
upload() {   # upload <MB> <beklenen-http-kodu>
  { printf '%%PDF-1.4\n'; head -c $(($1 * 1024 * 1024)) /dev/zero; } > /tmp/fatura.pdf
  code=$(curl -s -o /tmp/body -w '%{http_code}' -H "Host: erp.localtest.me" -H "Authorization: Bearer $token" \
    -F 'file=@/tmp/fatura.pdf;type=application/pdf' http://localhost/api/v1/attachments || true)
  [ "$code" = "$2" ] || { echo "HATA: $1 MB dosya yüklenince $code döndü ($2 bekleniyordu)"; head -c 400 /tmp/body; echo; exit 1; }
  echo "OK  $1 MB fatura dosyası ($code)"
}
upload 9 201
upload 15 413
echo "Kubernetes kurulumu doğrulandı."
