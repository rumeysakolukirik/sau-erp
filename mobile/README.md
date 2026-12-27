# SAÜ ERP — Mobil Uygulama (React Native / Expo)

Web ile aynı REST API'yi ve aynı Keycloak kimliğini kullanır (spec §3.3).

## Ekranlar

| Sekme | Ekranlar | Rol |
|---|---|---|
| Ana Sayfa | Bekleyen işler: yönetici onayı, açık gelen faturalar, taslak faturalar, kritik stok; çıkış | Hepsi |
| Cari | Arama → detay (bakiye, vadesi geçmiş, çek riski, kullanılabilir risk, açık faturalar) → **tahsilat** | Hepsi; tahsilat MUHASEBE |
| Stok | Ürün arama, **barkod okutma** (kamera), ürün detayı ve depo bazında stok, minimum altı | Hepsi |
| Faturalar | Satış faturası listesi (durum filtresi) → detay, tutarlar, kalemler, durum tarihçesi | MUHASEBE, SATIS, YONETICI |
| Onaylar | Açık gelen faturalar → kontroller → **kabul / ret / yönetici onayı** | MUHASEBE, YONETICI (merkez DEPO görüntüler, şube deposu görmez) |

## Giriş

OIDC Authorization Code + PKCE (`erp-mobile` istemcisi). Giriş ve 2FA ekranı sistem tarayıcısında açılır; şifre uygulamaya girmez.
Refresh token güvenli depoda (iOS Keychain / Android Keystore) tutulur; uygulama açılışında sessiz giriş yapılır, access token süresi dolmadan yenilenir.

## Çalıştırma

1. Backend'i başlatın (kök dizinde). Telefon "localhost"a ulaşamaz; bilgisayarın yerel ağ IP'sini kullanın:

   ```bash
   echo "KEYCLOAK_PUBLIC_URL=http://192.168.1.20:8180" >> .env
   docker compose up -d --build
   ```

2. Mobil ayarları:

   ```bash
   cd mobile
   cp .env.example .env      # EXPO_PUBLIC_API_URL ve EXPO_PUBLIC_KEYCLOAK_URL = aynı IP
   npm install
   npx expo start
   ```

3. Telefondaki **Expo Go** ile QR kodu okutun (aynı Wi-Fi) veya `a` (Android emülatör) / `i` (iOS simülatör).
   Emülatörde adresler: Android `http://10.0.2.2:...`, iOS simülatör `http://localhost:...`.

> Barkod okutma için kamera izni istenir. Expo Go'da yönlendirme adresi `exp://…/--/auth`, geliştirme derlemesinde `erp://auth` olur; ikisi de Keycloak'ta tanımlı.

## Test

```bash
npm test                                   # saf mantık: API istemcisi, oturum, tutar okuma, veri çekme, yetki
npx expo export --platform android         # tüm ekranların derlenmesi (CI'da da çalışır)
```

## Yapı

```
src/
  App.js                    NavigationContainer + AuthProvider
  config.js                 Sunucu adresleri (EXPO_PUBLIC_* veya app.json extra)
  auth/AuthContext.js       Keycloak PKCE girişi, güvenli depo, token yenileme, /me
  lib/apiCore.js            REST istemcisi (web ile aynı yanıt sözleşmesi; "İz no" taşır)
  lib/format.js, roles.js   Türkçe biçimlendirme, rol kuralları
  components/               Ortak arayüz parçaları, useQuery
  navigation/RootNavigator  Rol bazlı alt sekmeler + yığınlar
  screens/                  Ekranlar
```
