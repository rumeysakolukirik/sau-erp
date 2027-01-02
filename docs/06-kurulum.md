# Kurulum ve Ayarlar

Gereken: Docker Desktop. En kısa yol [README](../README.md#çalıştırma)'dedir; bu dosya ayrıntıları tutar.

```bash
docker compose up -d --build
```

| Adres | Ne |
|---|---|
| http://localhost:3000 | Web uygulaması (Keycloak girişine yönlendirir) |
| http://localhost:8080/swagger-ui | API belgesi |
| http://localhost:8080/actuator/health | Sağlık kontrolü |
| http://localhost:8180 | Keycloak yönetim konsolu (`admin` / `admin`) |
| http://localhost:8025 | Sahte posta kutusu (mailpit): uygulamanın gönderdiği e-postalar |

## Deneme kullanıcıları (yalnızca geliştirme)

Kullanıcılar OpenLDAP'ta (`infra/openldap/ldif/01-erp.ldif`), roller LDAP gruplarından gelir. Hepsinin şifresi `Sifre123!`.

| Kullanıcı | Rol | 2FA |
|---|---|---|
| `yonetici` | YONETICI | Zorunlu — ilk girişte Google/Microsoft Authenticator ile QR kodu okutulur |
| `muhasebe` | MUHASEBE | Zorunlu |
| `satis` | SATIS | Yok |
| `depo` | DEPO (merkez) | Yok |
| `sube` | DEPO (yönetici bir şubeye atar: Depolar ve Şubeler ekranı) | Yok |
| `bolge` | BOLGE_MUDURU (yönetici bölgesini atar) | Zorunlu |

> `sube` ve `bolge` Sprint 16'da eklendi. Keycloak ve LDAP deneme kullanıcılarını yalnızca ilk kurulumda yükler; eski kurulumda görünmüyorlarsa kimlik verisi yeniden kurulmalıdır.

> Apple Silicon (M1/M2/M3) Mac'lerde OpenLDAP imajı yalnızca amd64 olduğu için emülasyonla çalışır; ilk açılış birkaç dakika sürebilir.

## Gerçek e-posta gönderimi

Varsayılan kurulumda e-postalar dışarı çıkmaz, mailpit'e düşer. Gmail'den göndermek için:

1. `cp .env.example .env` (dosya zaten varsa `.env.example` içindeki `MAIL_*` bloğunu kopyalayın).
2. Google hesabında 2 Adımlı Doğrulama açıkken [uygulama şifresi](https://support.google.com/accounts/answer/185833) üretin.
3. `.env` içindeki `MAIL_*` satırlarını açıp doldurun. `.env` git'e girmez; şifreyi başka dosyaya yazmayın.
4. `docker compose up -d --build backend`, ardından uygulamada **Bildirim Ayarlarım** sayfasına gerçek adresinizi yazıp "Deneme e-postası gönder"e basın.

`MAIL_REDIRECT_TO` doluyken müşterilere gidenler dahil tüm e-postalar yalnızca o adrese gider; demo verisiyle çalışırken açık bırakın.

**E-postayla gelen faturalar** varsayılan olarak kapalıdır. Açmak için:

1. Gmail'de bir etiket oluşturun (ör. `Faturalar`) ve fatura e-postalarını filtreyle oraya yönlendirin. `INBOX` yazarsanız kişisel e-postalarınızdaki PDF ve XML ekleri de uygulamaya alınır.
2. `.env` içindeki `MAIL_INBOX_*` satırlarını açıp doldurun; şifre yine uygulama şifresidir.
3. `docker compose up -d --build`, ardından **Gelen Faturalar → Postadan gelenler → Şimdi oku**.

Kutu salt okunur açılır: e-postalar silinmez, taşınmaz, okundu sayılmaz.

## e-Fatura entegratörü

Ayar yazılmazsa deneme entegratörü (`mock`) çalışır. Bütün ayarlar `.env` içindeki `INTEGRATOR_*` satırlarıdır:

| Ayar | Anlamı |
|---|---|
| `INTEGRATOR_PROVIDER` | Sağlayıcının adı. Şu an yalnızca `mock` yazılıdır |
| `INTEGRATOR_BASE_URL`, `INTEGRATOR_USERNAME`, `INTEGRATOR_PASSWORD` | Gerçek sağlayıcıda zorunlu. Eksikse uygulama açılmaz ve log'da eksik ayarın adı yazar |
| `INTEGRATOR_CONNECT_TIMEOUT`, `INTEGRATOR_READ_TIMEOUT` | Bağlantı ve yanıt süresi sınırı (5 ve 30 saniye) |
| `INTEGRATOR_MOCK_FAULT` | Sunumda arıza göstermek için: `OFFLINE`, `LOST_RESPONSE`, `WRONG_CREDENTIALS`. Değiştirince `docker compose up -d backend` çalıştırın |

## İstek sınırı ve sağlık

Bir kullanıcının dakikada yapabileceği istek sayısı `.env` içindeki `RATE_LIMIT_*` satırlarıyla değişir (varsayılan: hata bildirimi 10, dışa aktarma ve PDF 20, rapor 60, arama 120). `RATE_LIMIT_ENABLED=false` sınırı kapatır.

Posta sunucuları ve entegratörün durumu, yönetici token'ı ile `/actuator/health/external` adresindedir. `/actuator/health` herkese açıktır ve yalnızca `UP` veya `DOWN` yazar.

## Gözlemlenebilirlik (loglar, trace'ler, metrikler → OpenSearch)

```bash
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d --build
```

| Adres | Ne |
|---|---|
| http://localhost:5601 | OpenSearch Dashboards — Dashboards → **SAÜ ERP — İşletim panosu**, Discover (`erp-logs-*`, `erp-metrics-*`), Observability → Trace analytics |

Her API yanıtındaki `X-Trace-Id` (arayüzde hata mesajındaki "İz no") ile Dashboards'ta o isteğin logları ve trace'i bulunur.

Docker'sız geliştirme ve testler için bkz. [Teknik Analiz §11](03-teknik-analiz-dokumani.md#11-geliştirme-ortamı).
