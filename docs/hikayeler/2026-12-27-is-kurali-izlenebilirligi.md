# İş kuralından koda ve teste izlenebilirlik

**Bir** projeyi inceleyen kişi (hoca veya ekibe yeni katılan geliştirici) **olarak**, her iş kuralının kodda nerede uygulandığını
ve hangi testle denetlendiğini tek tabloda görmek **istiyorum**, **böylece** "bu kural gerçekten çalışıyor mu?" sorusunun
yanıtını aramadan bulabilirim.

## Kabul kriterleri
1. İş analizi, kodda kullanılan bütün BR numaralarını tanımlar (BR-17 ve sonrası eksikti).
2. `docs/07-is-kurali-izlenebilirligi.md` her kural için en az bir kod ve bir test karşılığı gösterir.
3. Tabloda adı geçen sınıf veya metot yoksa ya da kodda tanımsız bir BR numarası varsa derleme kırmızı olur.
4. Testi olmayan kurallar için test yazılır: BR-02, BR-03 (boşluksuz numara), BR-05, BR-08, BR-15.

## Teknik notlar
- `BusinessRuleDocsTest` veritabanı istemez, saniyeler içinde çalışır; belgeleri ve kaynak dosyaları metin olarak okur.
- `InvoiceRuleIntegrationTest` gerçek PostgreSQL ile çalışır, 2111–2115 fatura yıllarını kullanır.
- Uygulama kodu, veritabanı ve arayüz değişmedi.

## Sunumda nasıl anlatılır
"İş analizindeki her kuralın bir numarası var; aynı numara kodda ve hata mesajında da geçiyor. Bu tablo kuraldan koda ve teste
götürüyor. Tablo elle yazıldı ama güncelliğini bir test koruyor: metodun adını değiştirirsek derleme kırmızı oluyor."
