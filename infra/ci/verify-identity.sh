#!/usr/bin/env bash
# Keycloak + OpenLDAP entegrasyonunu doğrular (CI'da ve yerelde çalıştırılabilir):
#   - realm içe aktarılmış mı
#   - LDAP kullanıcıları ile giriş yapılabiliyor mu
#   - LDAP grupları doğru realm rollerine eşleniyor mu (YONETICI → MFA_REQUIRED bileşik rolü dahil)
#   - token "iss" değeri backend'in beklediği adres mi
#   - tarayıcı akışı 2FA'lı özel akış mı
# Kullanım: docker compose up -d openldap keycloak && infra/ci/verify-identity.sh
set -euo pipefail

KC=${KC_URL:-http://localhost:8180}
REALM=erp
PASS='Sifre123!'

echo "Keycloak bekleniyor: $KC"
for i in $(seq 1 60); do
  if curl -sf "$KC/realms/$REALM/.well-known/openid-configuration" > /dev/null; then break; fi
  if [ "$i" = 60 ]; then echo "HATA: Keycloak hazır olmadı"; exit 1; fi
  sleep 5
done

token_payload() {
  local user=$1
  local resp
  resp=$(curl -s -X POST "$KC/realms/$REALM/protocol/openid-connect/token" \
    -d grant_type=password -d client_id=erp-ci -d client_secret=erp-ci-secret \
    -d scope=openid \
    --data-urlencode "username=$user" --data-urlencode "password=$PASS")
  python3 -c '
import sys, json, base64
r = json.loads(sys.argv[1])
if "access_token" not in r:
    sys.exit("token alınamadı: " + json.dumps(r))
p = r["access_token"].split(".")[1]
p += "=" * (-len(p) % 4)
print(base64.urlsafe_b64decode(p).decode())
' "$resp"
}

check() {
  local user=$1; shift
  local payload
  payload=$(token_payload "$user")
  python3 - "$payload" "$user" "$KC/realms/$REALM" "$@" <<'PY'
import sys, json
claims, user, issuer, *expected = json.loads(sys.argv[1]), sys.argv[2], sys.argv[3], *sys.argv[4:]
roles = set(claims.get("realm_access", {}).get("roles", []))
errors = []
if claims.get("preferred_username") != user:
    errors.append(f"preferred_username={claims.get('preferred_username')}")
if claims.get("iss") != issuer:
    errors.append(f"iss={claims.get('iss')} beklenen={issuer}")
for e in expected:
    if e.startswith("!"):
        if e[1:] in roles: errors.append(f"{e[1:]} rolü OLMAMALI")
    elif e not in roles:
        errors.append(f"{e} rolü eksik")
if errors:
    sys.exit(f"HATA {user}: " + "; ".join(errors) + f" | roller={sorted(roles)}")
print(f"OK  {user:9s} roller={sorted(r for r in roles if r.isupper())}")
PY
}

check yonetici YONETICI MFA_REQUIRED '!SATIS'
check muhasebe  MUHASEBE MFA_REQUIRED
check satis     SATIS '!MFA_REQUIRED' '!YONETICI'
check depo      DEPO '!MFA_REQUIRED'
check sube      DEPO '!MFA_REQUIRED'
check bolge     BOLGE_MUDURU MFA_REQUIRED '!DEPO'

# Yanlış şifre reddedilmeli
code=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$KC/realms/$REALM/protocol/openid-connect/token" \
  -d grant_type=password -d client_id=erp-ci -d client_secret=erp-ci-secret -d username=satis -d password=yanlis)
[ "$code" = 401 ] || { echo "HATA: yanlış şifre $code döndü (401 bekleniyordu)"; exit 1; }
echo "OK  yanlış şifre reddedildi"

# Realm'in tarayıcı akışı 2FA'lı özel akış olmalı (yönetim API'si üzerinden)
admin=$(curl -s -X POST "$KC/realms/master/protocol/openid-connect/token" \
  -d grant_type=password -d client_id=admin-cli \
  --data-urlencode "username=${KEYCLOAK_ADMIN:-admin}" --data-urlencode "password=${KEYCLOAK_ADMIN_PASSWORD:-admin}" \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["access_token"])')
flow=$(curl -s -H "Authorization: Bearer $admin" "$KC/admin/realms/$REALM" | python3 -c 'import sys,json; print(json.load(sys.stdin)["browserFlow"])')
[ "$flow" = browser-2fa ] || { echo "HATA: browserFlow=$flow"; exit 1; }
cond=$(curl -s -H "Authorization: Bearer $admin" "$KC/admin/realms/$REALM/authentication/flows/browser-2fa/executions" \
  | python3 -c 'import sys,json; print(",".join(e.get("providerId","") for e in json.load(sys.stdin)))')
case "$cond" in
  *conditional-user-role*auth-otp-form*) echo "OK  tarayıcı akışı: $cond" ;;
  *) echo "HATA: 2FA adımları akışta yok: $cond"; exit 1 ;;
esac

echo "Kimlik doğrulama kontrolleri başarılı."
