# Çalışma kuralları

SAÜ ERP: Spring Boot (Java 21) + React + React Native + PostgreSQL. Bu dosya, yapay zekâ ile kod yazılırken uyulacak kuralları tutar.

## Kurallar

1. **Her adım ayrı pull request olur.** Birleştirmeyi yalnızca proje sahibi yapar.
2. **Kodlamadan önce kısa bir plan yazılır:** ne değişecek, hangi dosyalar, nasıl denenecek.
3. **Katman yapısı ve isimlendirme korunur.** Yeni bir yol açmadan önce benzer bir modüle bakılır.
4. **Flyway'de eski dosya değiştirilmez.** Yeni sürüm dosyası eklenir; numara, açık PR'lardaki dosyalarla çakışmaz.
5. **Her iş kuralının testi olur.** Hata veren testler atlanmaz, kapatılmaz.
6. **İlgili `docs/` dosyası aynı PR'da güncellenir.**
7. **Hız iddiası ölçülerek yazılır:** önceki değer, sonraki değer, nasıl ölçüldüğü.
8. **PR açıklamasında şu bölüm bulunur:** "Ne değişti, neden, hoca ne sorabilir?"

## Yapı

- `backend/src/main/java/com/sau/erp/<modül>/`: `web` (Controller) → `service` → `repository` → `domain`; dışarıya `dto` döner, entity dönmez.
- `frontend/src/pages/<modül>/`: ekranlar. Ortak parçalar `components/`, `hooks/`, `utils/`.
- `mobile/`: React Native (Expo). `e2e/`: Playwright ekran turu. `k8s/`, `infra/`: kurulum.

## Kod alışkanlıkları

- API yanıtı `ApiResponse` zarfıyla döner. Boş alanlar JSON'a hiç yazılmaz; arayüzde `=== null` yerine `=== undefined` veya `== null` kullanılır.
- İş kuralı hatası `BusinessException`, kayıt yoksa `NotFoundException`. Mesajlar Türkçe olur ve varsa kural kodunu (BR-13 gibi) taşır.
- Para ve miktar `BigDecimal`, yuvarlama `HALF_UP`. Tarih hesabında saat dilimi `Europe/Istanbul`.
- Yetki `@PreAuthorize` ile backend'de denetlenir; arayüzde gizlemek yetki sayılmaz.
- Onaylı belge ve hareket silinmez, ters kayıtla düzeltilir.
- Test adları Türkçe ve `alt_cizgili` olur. Entegrasyon testleri `IntegrationTestBase`'den türer ve aynı veritabanını paylaşır: her sınıf kendi cari/ürün kodlarını ve kendi fatura yılını kullanır.

## Komutlar

```bash
cd backend && mvn verify                        # birim ve entegrasyon testleri (Docker gerekir)
cd frontend && npm ci && npm test && npm run build
cd mobile && npm ci && npm test
docker compose up -d --build                    # tüm uygulama, http://localhost:3000
```

## Güvenlik

Depo herkese açıktır. Şifre, anahtar ve gerçek kişi bilgisi commit edilmez; gizli değerler yalnızca `.env` dosyasında durur.
