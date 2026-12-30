# DevOps: CI/CD, Kubernetes ve Performans

## 1. CI hattı (GitHub Actions — `.github/workflows/ci.yml`)

Her push ve pull request'te çalışır. Bir PR, tüm işler yeşil olmadan birleştirilmez.

```mermaid
flowchart LR
  B[Backend<br/>derleme + 120+ test<br/>Testcontainers PostgreSQL] --> D[Docker imajları]
  F[Frontend<br/>Vitest + Vite build] --> D
  M[Mobil<br/>Vitest + Android paketi]
  I[Kimlik<br/>Keycloak + OpenLDAP<br/>gerçek token] --> D
  B --> O[Gözlemlenebilirlik<br/>log ve trace<br/>OpenSearch'e ulaşıyor mu]
  B --> K[Kubernetes<br/>kind kümesine kurulum<br/>+ duman testi]
  F --> K
  B --> P[Performans<br/>k6: 30 istek/sn, p95 < 500 ms]
```

| İş | Ne kanıtlıyor |
|---|---|
| Backend | Derleme; birim ve gerçek PostgreSQL'e karşı entegrasyon testleri (Flyway migration'ları dahil) |
| Frontend | Birim testleri ve üretim paketi |
| Mobil | Birim testleri; `expo export` ile tüm ekranların Android için derlenmesi |
| Kimlik | Realm içe aktarımı, LDAP kullanıcılarıyla giriş, grup → rol eşlemesi, 2FA akışı, token `iss` |
| Gözlemlenebilirlik | Bilinen bir trace id ile istek → aynı id'nin hem log (Kafka yolu) hem span (OTel yolu) olarak OpenSearch'te bulunması |
| **Kubernetes** | Manifestlerin şema doğrulaması (kubeconform); kind kümesine kurulum; tüm rollout'ların hazır olması; ingress üzerinden web, Keycloak ve API'nin yanıt vermesi; 9 MB fatura dosyasının yüklenmesi; güncelleme sırasında hiçbir isteğin düşmemesi (`verify-k8s-rollout.sh`) |
| **Performans** | 2.000 carilik toplu aktarım < 10 sn; ardından 60 sn × 30 istek/sn karışık yük; eşikler aşılırsa iş kırmızı |
| Docker imajları | Backend ve frontend imajlarının derlenmesi; ağa yalnızca web, API ve Keycloak portlarının açılması (`verify-compose-ports.sh`) |

## 2. CD tasarımı (önerilen)

Proje teslim kapsamında otomatik dağıtım yapılmaz; hat aşağıdaki gibi genişletilebilir:

1. `main`'e birleştirme → imajlar `ghcr.io/<kullanıcı>/erp-backend:<commit>` olarak itilir (aynı Dockerfile'lar).
2. **Staging**: `k8s/` kustomize tabanı + `overlays/staging` (imaj etiketi, alan adı, gerçek sırlar External Secrets'tan). `kubectl apply` veya Argo CD (GitOps) ile otomatik.
3. Staging'de duman testi (`infra/ci/verify-k8s.sh` ile aynı kontroller) ve kısa k6 koşusu.
4. **Üretim**: elle onaylı GitHub Environment; aynı imaj (yeniden derleme yok). Backend `RollingUpdate maxUnavailable: 0` ile kesintisiz güncellenir; Flyway migration'ları geriye uyumlu yazılır.
5. Geri dönüş: önceki imaj etiketine `kubectl rollout undo` / Argo CD geçmişi.

## 3. Kubernetes (`k8s/`)

| Kaynak | Not |
|---|---|
| `postgres` StatefulSet + headless Service | Kalıcı disk (PVC), `pg_isready` probları |
| `openldap`, `keycloak` Deployment | Realm ve LDIF dosyaları Compose ile ortak (`infra/`), ConfigMap olarak bağlanır; Keycloak `startup/readiness/liveness` probları yönetim portundan |
| `backend` Deployment (2 kopya) | `RollingUpdate maxUnavailable: 0` ve 5 sn `preStop` beklemesi (kapanan kopyaya istek gitmesin); Spring Boot `liveness`/`readiness` probları; veritabanını bekleyen initContainer; root olmayan kullanıcı; kaynak istek/limitleri |
| `backend` HPA | CPU %70 → 2–5 kopya |
| `backend` PodDisruptionBudget | Bakımda en az 1 kopya ayakta |
| `frontend` Deployment (2 kopya) | nginx: statik dosyalar + `/api` → `backend` servisi |
| Ingress | `erp.localtest.me` (web), `keycloak.erp.localtest.me` (kimlik). `*.localtest.me` 127.0.0.1'e çözülür |
| ConfigMap / Secret | `configMapGenerator`/`secretGenerator`; sırlar yalnızca demo değerleri |

Yerelde denemek (Docker + kind + kubectl):

```bash
kind create cluster --name erp --config infra/ci/kind-config.yaml
kubectl apply -f https://raw.githubusercontent.com/kubernetes/ingress-nginx/controller-v1.15.1/deploy/static/provider/kind/deploy.yaml
docker build -t erp-backend:latest backend
docker build -t erp-frontend:latest --build-arg VITE_KEYCLOAK_URL=http://keycloak.erp.localtest.me frontend
infra/ci/verify-k8s.sh
```

Sonra tarayıcıda http://erp.localtest.me (kullanıcılar [Kurulum ve Ayarlar](06-kurulum.md)'daki gibi).

## 4. Performans testi (`perf/k6/erp-load.js`)

- **Hazırlık:** veri geçişi API'si ile 2.000 cari tek pakette aktarılır (toplu yazma da ölçülür) ve demo ürünler yüklenir.
- **Yük:** 60 sn boyunca saniyede 30 istek — cari arama (%30), cari detay + bakiye/risk (%20), ürün listesi, fatura listesi, yönetici panosu, satış raporu.
- **Eşikler:** hata < %1; tüm istekler p95 < 500 ms, p99 < 2 sn (spec: < 2 sn); pano ve satış raporu p95 < 1 sn.
- Sonuç özeti CI çıktısında; ayrıntı `k6-sonuc` artifact'inde (JSON).

```bash
docker compose up -d --build
docker run --rm --network host -v "$PWD":/src -w /src/perf/k6 grafana/k6:1.8.3 run erp-load.js
```

Performans için alınan önlemler: raporlar ve pano toplamaları SQL'de yapar (satırlar Java'ya taşınmaz); liste uçları sayfalıdır; sık aranan alanlarda indeksler (V1–V6); cari risk hesabında tek sorgu; web'de uzun ekstreler **sanallaştırılır** (10.000 satırlık ekstrede bile yalnızca görünen ~30 satır çizilir — `useVirtualRows`).
