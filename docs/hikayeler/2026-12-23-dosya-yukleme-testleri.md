# Dosya yükleme modülü için güvenlik testleri ve anlaşılır hata yanıtları

**Bir** muhasebe kullanıcısı **olarak**, fatura PDF'i, UBL XML'i veya irsaliye taramasını yüklerken sistemin
zararlı dosyayı reddetmesini ve hatalı yüklemede ne olduğunu açıkça söylemesini **istiyorum**, **böylece**
yüklenen belgelere güvenebilir, "beklenmeyen hata" ile karşılaşmadan sorunu kendim düzeltebilirim.

## Kabul kriterleri
1. MUHASEBE veya YONETICI geçerli bir PDF/XML/PNG/JPEG yüklediğinde 201 döner; yanıtta dosya adı, tür, boyut ve
   içeriğin **SHA-256** özeti bulunur; DEPO indirdiğinde aynı baytlar gelir.
2. İndirmede `X-Content-Type-Options: nosniff` ve betikleri kapatan `Content-Security-Policy` (`default-src 'none'`,
   `sandbox`) başlıkları vardır; XML dosyaları `text/plain` olarak sunulur.
3. "fatura.pdf" adıyla HTML yüklenirse (tür ile içerik imzası uyuşmazsa) 400 ve "uyuşmuyor" mesajı döner;
   izin verilmeyen tür ve boş dosya da alan bazlı 400 ile reddedilir.
4. Dosya adındaki klasör yolu atılır (`../../etc/passwd.pdf` → `passwd.pdf`); Türkçe adlar indirmede
   `filename*=UTF-8''…` ile bozulmadan gelir.
5. `file` alanı olmayan istek ve 10 MB sınırını aşan dosya **500 yerine 400** ve Türkçe açıklama döner.
6. SATIS ve DEPO yükleyemez (403), SATIS indiremez (403), oturumsuz istek 401, olmayan dosya 404 döner.

## Teknik notlar
- Modülün (`attachment/`) daha önce hiç testi yoktu. Yeni: `AttachmentIntegrationTest` (7 test, Testcontainers ile
  gerçek PostgreSQL; dosyalar `java.io.tmpdir/erp-files` altına yazılır) ve `GlobalExceptionHandlerUploadTest` (birim).
- Testleri yazarken bulunan eksik: `GlobalExceptionHandler` `MissingServletRequestPartException` ve
  `MaxUploadSizeExceededException`'ı tanımıyordu; ikisi de genel `Exception` işleyicisine düşüp 500 dönüyordu.
  İlki `BAD_REQUEST`, ikincisi `file` alanlı `VALIDATION_ERROR` (400) olarak eklendi.
- Servisteki `erp.storage.max-bytes` kontrolü, Spring'in `spring.servlet.multipart.max-file-size` sınırıyla aynı
  (10 MB) olduğu için gerçekte hiç çalışmıyordu; sınırı artık Spring yakalıyor ve aynı mesajla yanıtlanıyor.
- Veritabanı veya arayüz değişikliği yok.

## Sunumda nasıl anlatılır
"Kullanıcının yüklediği dosyaya, tarayıcının söylediği türe bakarak güvenmiyoruz: dosyanın ilk baytlarına
bakıp gerçekten PDF mi, PNG mi kontrol ediyoruz; XML'i de düz metin olarak sunup içine gömülü bir betiğin
çalışmasını engelliyoruz. Bunların hepsini otomatik testlerle kanıtladık; testleri yazarken iki hatalı yüklemenin
500 döndüğünü fark edip anlaşılır 400 mesajına çevirdik."

**Güncelleme (2026-12-26):** Sunucunun dil ayarı UTF-8 değilken Türkçe harfli dosya adı 500 dönüyordu. Ad artık metin olarak ayrılıyor (`AttachmentService.baseName`).
