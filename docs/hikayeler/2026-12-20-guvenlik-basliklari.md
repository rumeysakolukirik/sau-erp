# Web arayüzüne HTTP güvenlik başlıkları

**Bir** sistem yöneticisi **olarak**, ERP web arayüzünün tarayıcıya güvenlik başlıklarıyla sunulmasını **istiyorum**,
**böylece** sayfa başka bir sitenin içine gömülüp kullanıcı kandırılamaz (clickjacking), tarayıcı dosya türünü
tahmin ederek zararlı içerik çalıştırmaz ve kullanıcının açtığı kayıt adresleri dış sitelere sızmaz.

## Kabul kriterleri
1. Ana sayfa (`/`) ve React Router yolları (ör. `/cari/1`) şu başlıklarla döner: `X-Frame-Options: SAMEORIGIN`,
   `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`,
   `Permissions-Policy` (kamera, mikrofon, konum, ödeme kapalı) ve
   `Content-Security-Policy: frame-ancestors 'self'; object-src 'none'; base-uri 'self'; form-action 'self'`.
2. Yanıtlar nginx sürümünü göstermez (`server_tokens off`).
3. API yanıtları (`/api/...`) Spring Security başlıklarını (`X-Frame-Options: DENY`, `nosniff`, `Cache-Control: no-store`)
   hem 200 hem 401 yanıtında taşır; nginx bunları ikinci kez eklemez (çift başlık olmaz).
4. Keycloak ile giriş, 2FA ve uygulama ekranları önceki gibi çalışır (CI ekran turu yeşil).
5. Kontroller CI'da otomatik yapılır: Kubernetes işinde `infra/ci/verify-k8s.sh`, backend işinde
   `SecurityHeadersIntegrationTest`.

## Teknik notlar
- Başlıklar yalnızca `location /` içinde; nginx'te bir `location` kendi `add_header`'ını tanımlarsa üst seviyedekiler
  miras alınmaz, bu yüzden `/api/` bloğuna konmadı (API başlıkları backend'den gelir).
- `always` parametresi 404/500 gibi hata yanıtlarına da başlık ekler.
- CSP bilinçli olarak dar tutuldu: `script-src` / `connect-src` eklenmedi, çünkü Keycloak adresi derleme anında
  değişiyor (`VITE_KEYCLOAK_URL`) ve yanlış bir kural girişi bozabilir. Sonraki adım: `script-src 'self'` ve
  Keycloak adresini içeren `connect-src` (önce `Content-Security-Policy-Report-Only` ile denenmeli).
- `SAMEORIGIN` (DENY değil): ileride Keycloak sessiz oturum kontrolü (`silent-check-sso.html`) aynı kökenden iframe
  kullanırsa bozulmasın.
- HSTS eklenmedi: geliştirme ortamı HTTP; HTTPS sonlandırması ingress'te yapılırsa orada açılmalı.

## Sunumda nasıl anlatılır
"Web arayüzünü sunan nginx'e OWASP'ın önerdiği güvenlik başlıklarını ekledim. Örneğin sayfamız başka bir sitenin
içine gömülemiyor, bu da 'clickjacking' saldırısını engelliyor. API tarafında aynı başlıkları Spring Security
zaten ekliyor; ikisini de CI'da otomatik test ediyorum, tarayıcıda F12 → Network → Response Headers'tan
gösterebilirim."
