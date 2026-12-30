#!/usr/bin/env bash
# Compose'un dışarıya hangi portları açtığını denetler (CI'da ve yerelde çalışır; container başlatmaz).
# "5432:5432" yazımı portu bilgisayarın bütün ağ arayüzlerinde açar: aynı Wi-Fi'daki herkes erişir. Ağdan yalnızca web, API
# ve Keycloak'a girilebilir (telefonla deneme bunları kullanır); diğer portlar 127.0.0.1'e bağlı olmalıdır.
# Kullanım: infra/ci/verify-compose-ports.sh
set -euo pipefail

docker compose -f docker-compose.yml -f docker-compose.observability.yml config --format json | python3 -c '
import json, sys
ALLOWED = {"frontend:80", "backend:8080", "keycloak:8080"}
errors = []
for name, service in sorted(json.load(sys.stdin)["services"].items()):
    for port in service.get("ports", []):
        target, host = str(port["target"]), port.get("host_ip", "")
        local = host == "127.0.0.1"
        if not local and f"{name}:{target}" not in ALLOWED:
            errors.append(f"HATA: {name} servisinin {target} portu bütün ağa açık (127.0.0.1 ile sınırlayın)")
        else:
            print("OK ", name, target, "->", host or "bütün arayüzler", port.get("published"))
if errors:
    sys.exit("\n".join(errors))
'
