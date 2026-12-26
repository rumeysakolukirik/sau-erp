# Hata avı — 2026-12-25 — Güvenlik ve kimlik (`common/security`, `user/`, Keycloak, oturum)

## İncelenen dosyalar
- `common/security/*`, `common/exception/GlobalExceptionHandler.java`, `common/logging/*`, `common/parameter/*`, `audit/*`
- `user/*`, `stock/service/BranchScope.java`, `stock/service/UserScopeService.java`, `attachment/*`
- Tüm Controller'ların `@PreAuthorize` ifadeleri
- `infra/keycloak/import/erp-realm.json`, `infra/openldap/ldif`, `infra/ci/verify-identity.sh`, `k8s/keycloak.yaml`
- Web oturumu: `frontend/src/auth`, `context/AuthContext.jsx`; mobil oturum: `mobile/src/auth`, `mobile/src/lib`

## Bulunan hatalar

### 1. Keycloak verisi yeniden kurulunca kimse giremiyordu
- **Senaryo:** Kullanıcılar uygulamayı kullanmış. Keycloak verisi sıfırlanır: Kubernetes'te Keycloak'ın kalıcı diski yok,
  pod yenilenince olur; Compose'da `docs/06-kurulum.md` kimlik verisinin yeniden kurulmasını önerir. LDAP kullanıcısı
  yeni bir Keycloak kimliği (`sub`) alır.
- **Yanlış sonuç:** `app_user` yalnızca `sub` ile aranıyordu; bulunamayınca aynı kullanıcı adıyla ikinci kayıt açılmaya
  çalışılıyor, `username` tekilliği bozulduğu için `GET /me` 409 dönüyordu. Uygulama hiçbir eski kullanıcıya açılmıyordu.
- **Düzeltme:** `CurrentUserService.findUser` kimlikle bulamazsa kullanıcı adıyla arar; `/me` kaydı yeni kimliğe bağlar
  (`AppUser.relink`). Geçmiş kayıtlar, bildirim ayarı ve şube ataması korunur.
- **Test:** `UserIdentityIntegrationTest.keycloak_yeniden_kurulunca_kullanici_ayni_kayitla_girer_ve_sube_siniri_korunur`

### 2. Aynı durumda şube çalışanı merkez sayılıyordu
- **Senaryo:** (1)'deki kullanıcı bir şubeye atanmış `DEPO` çalışanı; token'ıyla `/me` dışında bir uç noktayı çağırır.
- **Yanlış sonuç:** `BranchScope` kaydı bulamayınca sınır yok kabul ediyordu; çalışan bütün depoları ve gelen kutusunu görüyordu.
- **Düzeltme:** `currentUser()` ve `currentUserId()` da aynı `findUser` aramasını kullanır.
- **Test:** Aynı testte, `/me` çağrılmadan önce `GET /warehouses` yalnızca kendi şubesini döner.

### 3. Şube çalışanı tedarikçi faturalarının dosyalarını indirebiliyordu
- **Senaryo:** Şubeye atanmış `DEPO` çalışanı `GET /attachments/1`, `/2`, `/3`… adreslerini dener.
- **Yanlış sonuç:** Gelen kutusu şubeye kapalı olduğu hâlde (403) faturanın PDF/XML dosyası, alış fiyatlarıyla birlikte iniyordu.
- **Düzeltme:** `AttachmentController.download` gelen kutusuyla aynı kuralı kullanır: `DEPO` yalnızca merkezdeyse.
- **Test:** `sube_calisani_gelen_fatura_dosyasini_indiremez_merkez_deposu_indirir`

### 4. Web: kısa ağ kesintisi giriş sayfasına atıyor, form kayboluyordu
- **Senaryo:** Fatura formu doldurulurken bağlantı bir an kesilir; tam o sırada token yenilenmesi gerekir.
- **Yanlış sonuç:** Her yenileme hatası "oturum bitti" sayılıyor, tarayıcı Keycloak'a yönleniyor, girilenler siliniyordu.
- **Düzeltme:** `auth/session.js`: yalnızca Keycloak reddederse (400/401) girişe gidilir; aksi hâlde sayfada hata mesajı gösterilir.
- **Test:** `frontend/src/auth/session.test.js`

### 5. Mobil: aynı kesinti kayıtlı oturumu siliyordu, üstelik token her istekte yenileniyordu
- **Senaryo:** Telefon asansörde bağlantıyı kaybeder veya uygulama açılırken ağ gider.
- **Yanlış sonuç:** Refresh token güvenli depodan siliniyor, kullanıcı şifre ve 2FA ile baştan giriyordu. `shouldRefresh()`
  10 dakikalık pay bırakır; erişim token'ı 5 dakikalık olduğundan her API isteği önce Keycloak'a gidiyor, bu da riski büyütüyordu.
- **Düzeltme:** `lib/session.js`: 30 saniye pay, aynı anda gelen isteklere tek yenileme, oturum yalnızca Keycloak reddederse kapanır.
- **Test:** `mobile/src/lib/session.test.js`

### 6. Web: "Oturum başlatılamadı" ekranındaki "Tekrar dene" hiç çalışmıyordu
- **Senaryo:** Girişten dönüşte token alınırken Keycloak yanıt vermez; kullanıcı "Tekrar dene"ye basar.
- **Yanlış sonuç:** Başarısız başlatma sonucu saklandığı için aynı hata anında geri geliyordu (`keycloak-js` ikinci kez başlatılamaz).
- **Düzeltme:** Düğme sayfayı yeniden yükler.
- **Test:** Otomatik testi yok (projede React bileşen testi altyapısı bulunmuyor); elle denenmeli.

## Şüpheler (düzeltilmedi)
- **Kubernetes'te TOTP kayıtları kalıcı değil:** Keycloak pod'u yenilenince 2FA kayıtları silinir ve şifreyi bilen ilk kişi yeni
  TOTP kurabilir. Yalnızca Keycloak'a disk vermek yetmez: OpenLDAP'ın da diski yok, `entryUUID` değerleri değişirse eşleşme
  bozulabilir. İkisine birlikte kalıcı disk verilmeli.
- **Kullanıcı adının başkasına verilmesi:** Ayrılan birinin kullanıcı adı yeni birine verilirse kayıt ve şube ataması ona geçer.
  Kullanıcı adları yeniden kullanılmamalı.
- **`app_user.is_active` girişte denetlenmiyor:** Kullanıcı kapatma LDAP/Keycloak'ta yapılıyor; sütunu değiştiren ekran da yok.
- **`aud` denetlenmiyor:** Realm'deki her istemcinin token'ı kabul edilir. Bugün üç istemci de bu uygulamanın; başka uygulama
  eklenirse `aud` kontrolü gerekir.
- **İlk girişte eşzamanlı iki istek** aynı kullanıcıyı iki kez eklemeye çalışıp birinde 409 alabilir; yeniden denemede düzelir.
- **`GET /stock/below-minimum`** şube çalışanına tüm depoların toplamını gösterir (depo kırılımı yok); bilinçli mi, teyit edilmeli.

## Temiz bulunan noktalar
- `/me` dışındaki bütün uç noktalarda `@PreAuthorize` var; `/me` her girişe açık olmalı.
- `alg`, imza, süre ve `iss` doğrulanıyor; oturum tutulmuyor, çerez olmadığı için CSRF'nin kapalı olması doğru.
- Realm: PKCE zorunlu, `erp-web` ve `erp-mobile` için şifreyle token kapalı, kaba kuvvet koruması açık, 2FA üç yetkili rolde.
- Dosya yolu enjeksiyonu kapalı (UUID ad), içerik imzası denetleniyor, XML betiksiz sunuluyor; istek gövdesi loglanmıyor.

Not: `docs/04-api-endpoint-listesi.md` başka bir açık günlük PR'da değiştiği için burada güncellenmedi. Birleştirmeden sonra
`GET /attachments/{id}` satırının rolü "MUHASEBE, YONETICI, DEPO (merkez)" olmalı.
