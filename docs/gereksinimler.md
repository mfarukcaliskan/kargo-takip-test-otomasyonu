# Fonksiyonel Gereksinimler

Bu dosya README'den çıkarılmış, numaralandırılmış gereksinim listesidir. AI Agent test aşaması (`src/test/java/tk/kargo/ai/`) bu dosyayı okuyarak test senaryoları üretir ve mevcut testlerle karşılaştırır.

Biçim (ajan tarafından ayrıştırılır): `- **FR-NN** (anahtar: kelime1, kelime2): gereksinim metni`.
`anahtar` kelimeleri, mevcut test sınıf ve metot adlarıyla eşleştirme için kullanılır (büyük/küçük harf ve Türkçe karakter farkı gözetilmez).

## Kargo ücreti ve sepet

- **FR-01** (anahtar: ucret, agirlik, kargoucreti): Kargo ücreti `50 TL + yukarı yuvarlanmış her kg için 15 TL` olarak hesaplanır. Örnek: 1,5 kg için 80 TL; tam 1,0 kg için 65 TL.
- **FR-02** (anahtar: agirlik, 30, sinir): Ağırlık 0 ile 30 kg arasında olmalıdır; bu aralığın dışındaki değerler reddedilir (sunucu hatası değil, istemci hatası olarak).
- **FR-03** (anahtar: sepet, bos): Boş sepetle sipariş oluşturulamaz.
- **FR-04** (anahtar: bakiye, yetersiz, odeme): Bakiye yetersizse sipariş oluşturulmaz; başarılı siparişte tutar (ürün + kargo) cüzdandan düşer.
- **FR-05** (anahtar: sepet, urun, adet): Müşteri ürünü adet seçerek sepete ekler; sepet ürün tutarını, toplam ağırlığı, kargo ücretini ve genel toplamı gösterir. Sepetten ürün çıkarılabilir. Geçersiz ürün veya adet reddedilir.
- **FR-06** (anahtar: adres, siparis): Siparişte teslimat adresi geçerli olmalıdır (en az 20 harf); geçersiz adres reddedilir.
- **FR-07** (anahtar: urun, ara, arama, liste): Ürün listesi girişsiz görülebilir ve ürün adıyla aranabilir.

## Hesap, oturum ve roller

- **FR-08** (anahtar: giris, parola, hatali): Doğru kullanıcı adı ve parola ile giriş yapılır; hatalı giriş reddedilir ve hangi alanın yanlış olduğu belirtilmez.
- **FR-09** (anahtar: cikis, oturum, ben): Oturum çerezle taşınır; çıkıştan sonra oturum geçersiz olur ve giriş gerektiren uçlar 401 döner.
- **FR-10** (anahtar: rol, yetki, gorevli, yonetici, musteri): Roller ayrıdır. Müşteri uçları (sepet, sipariş, cüzdan) yalnızca müşteri içindir; görevli uçları (sipariş kabul/red, kargo ilerletme) görevli ve yöneticiye açıktır; bakiye yükleme yalnızca yöneticiye açıktır. Yetkisiz erişim 401 (girişsiz) veya 403 (rol yetersiz) döner.
- **FR-11** (anahtar: bakiye, yukle, yonetici): Yönetici bir müşteriye demo bakiye yükleyebilir; negatif veya geçersiz tutar kabul edilmez.
- **FR-12** (anahtar: cuzdan, hareket, bakiye): Müşteri cüzdan bakiyesini ve hareketlerini görür. Başlangıç müşterisi `taha` 2500 TL bakiyeyle başlar.

## Sipariş ve görevli işlemleri

- **FR-13** (anahtar: siparis, kabul, kargo, olustur): Görevli bekleyen siparişi kabul edince takip numaralı kargo oluşur; sipariş durumu değişir.
- **FR-14** (anahtar: red, reddet, iade, ucret): Görevli siparişi reddederse tutar müşterinin cüzdanına iade edilir.
- **FR-15** (anahtar: teslim, kod, ilerlet, dagitim): Kargo durumu yalnızca görevli tarafından ilerletilir. Dağıtımdaki kargo, doğru dört haneli teslimat kodu girilmeden teslim edilmiş olmaz.
- **FR-16** (anahtar: gecersiz, durum, cakisma, ayni): Olmayan sipariş veya kargo üzerinde işlem yapılamaz (404/400); durumla çelişen işlem 409 veya 400 döner, 5xx dönmez.

## Takip, gizlilik ve maskeleme

- **FR-17** (anahtar: takip, kod, dogrulama, yanlis): Girişsiz takip, takip numarası ve altı haneli doğrulama kodu gerektirir; yanlış kod veya bilinmeyen numara ayrıntı göstermez (404).
- **FR-18** (anahtar: maskele, kisisel, gizli, telefon, ad): Girişsiz takipte gönderici/alıcı adı, telefon ve adres maskelenir; tam telefon, teslimat kodu ve ödeme bilgisi yanıtta bulunmaz.
- **FR-19** (anahtar: takip, kargolarim, kendi, musteri): Müşteri yalnızca kendisine ait kargoları görür; kargo listesinde takip kodu müşterinin kendisine gösterilir.
- **FR-20** (anahtar: hareket, gecmis, saat, konum): Takip ayrıntısı saat ve konum içeren hareket geçmişini, tahmini teslimi ve durumu gösterir.

## Web API genel davranışı

- **FR-21** (anahtar: saglik, uygulama, up): `GET /api/saglik` uygulamanın ayakta olduğunu bildirir (dağıtım doğrulaması için).
- **FR-22** (anahtar: yontem, 405, allow, bulunamadi, 404): Desteklenmeyen yöntem 405 ve `Allow` başlığı, bilinmeyen adres 404 döner.
- **FR-23** (anahtar: hata, yigin, sunucu, 500): Hata yanıtları JSON `{"hata": "..."}` biçimindedir; yığın izi, sınıf adı veya iç ayrıntı sızdırmaz. Geçersiz girdi 5xx üretmez.
- **FR-24** (anahtar: telefon, adres, ad, dogrulama, form): Kargo oluştururken adlar, telefon (`05` ile başlayan 11 hane veya `+90`), adres (en az 20 harf), içerik ve ağırlık doğrulanır.
- **FR-25** (anahtar: kayit, kalici, veridepo, dosya): Konsol verileri yerel kayıt dosyasında saklanır ve yeniden açılışta korunur.
- **FR-26** (anahtar: konsol, menu, giris, takip): Konsol uygulamasında giriş, rol menüleri ve girişsiz takip akışı çalışır.
