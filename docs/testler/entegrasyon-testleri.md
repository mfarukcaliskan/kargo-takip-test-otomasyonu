# Entegrasyon Testleri

Ders: Yazılım Doğrulama ve Geçerleme. Bu aşama bileşenlerin **birlikte** doğru çalıştığını doğrular:
HTTP katmanı (`WebSunucu`) + `KargoSistemi` + `HesapServisi` + `VeriDeposu` + yardımcı sınıflar.
Mock kullanılmaz; her test gerçek nesneleri ve gerçek HTTP/dosya sistemini kullanır.

Çalıştırma: `mvn -B verify -Pintegration` (birim testleri atlanır, yalnızca `**/integration/*IT.java` koşar).

## İzolasyon ve araçlar

- Her test kendi `KargoSistemi` + `HesapServisi` + `WebSunucu` örneğini kurar (`new WebSunucu(...).baslat(0)` ile rastgele boş port) ve `@AfterEach` içinde durdurur. Testler arası paylaşılan durum yoktur.
- Destek sınıfı `Ortam` (paket `tk.kargo.integration`): sunucu kurulumu, `java.net.http.HttpClient` + `CookieManager` ile oturumlu istemci, Jackson ile JSON ayrıştırma, bildirim mesajından regex ile kod ayıklama.
- Paket-özel metotlar kullanılmaz; takip kodu `/api/kargolarim` veya bildirim mesajından, teslim kodu bildirim mesajından (ya da hazır 1234/5678) elde edilir.
- `VeriDeposuEntegrasyonIT` gerçek dosya sistemini `@TempDir` ile kullanır.

## Test sınıfları

| Sınıf | Test | Kapsam |
|---|---|---|
| `WebApiIT` | 27 | Sağlık, statik dosyalar, ürün arama, giriş/çıkış/oturum, 401/403/404/405 (+`Allow`), bozuk sayı girdileri (400), girişsiz takip (200/404), kişisel bilgi maskeleme, JSON alan tipleri, gizli alanların (takipKodu/teslimKodu) sızmaması |
| `SiparisAkisiIT` | 15 | Sepet toplamı ve kargo ücreti (50 + 15/kg, yukarı yuvarlama), sipariş, bakiye düşümü, görevli kabulü, kargo oluşumu, ilerletme, yanlış teslim kodu (400), teslim, bildirimler, teslim edilemedi, red + bakiye iadesi, yetersiz bakiye, boş sepet, geçersiz adres, müşteri veri izolasyonu |
| `TutarlilikVeEsZamanlilikIT` | 8 | 30 iş parçacığı ile sepet/sipariş yarışı (toplam harcama = bakiye farkı, ürün korunumu, ardışık sipariş no), aynı sepete 24 eş zamanlı sipariş (1×201), 24 eş zamanlı kabul (1×200 + 23×409), kabul/red yarışı (tek karar, tek iade), eş zamanlı bakiye yükleme, tekrarlanan çıkış (idempotent), eş zamanlı girişler |
| `VeriDeposuEntegrasyonIT` | 7 | Web ile yapılan işlemlerin kaydet/yükle sonrası birebir aynı olması (sipariş, kargo, takip kodu, bakiye, envanter, bildirim, sayaçlar), yükleme sonrası akışın sürmesi, dosya yoksa varsayılan veri, bozuk/boş/kesik/yanlış tür dosyalarda `IOException` ve dosyanın değişmemesi, geçici dosya bırakmama, bağımsız kopya |
| `KonsolServisEntegrasyonIT` | 13 | İade zinciri (teslim → iade talebi → kabul → dönüş kargosu → teslim → cüzdan iadesi), iade reddi ve ön koşulları, karşı ödemeli gönderi (alıcı onayı → görevli kabulü → teslim, alıcı/görevli reddi), şubeden teslim tercihi, `UcretHesaplayici` sınırları, `KisiselBilgiMaskeleyici`, hesap yönetimi |

Toplam: 70 test (67 çalışan, 3 bilinen üretim hatası için `@Disabled`).

## HTTP durum kodu tablosu

| Kod | Anlam | Örnek senaryo (test) |
|---|---|---|
| 200 | Başarılı | Giriş, çıkış (tekrarında da), kabul, red, ilerlet, takip, bakiye yükleme |
| 201 | Oluşturuldu | `POST /api/sepet`, `POST /api/siparis` |
| 400 | Geçersiz girdi / iş kuralı ihlali | Hatalı parola, `adet=abc`, `adet=21`, boş sepet, kısa adres, yetersiz bakiye, yanlış teslim kodu, JSON gövde ile giriş, bilinmeyen sipariş/kargo numarası |
| 401 | Giriş gerekli | Çerezsiz veya sahte çerezli istek, çıkış sonrası istek |
| 403 | Yetki yok | Müşteri → görevli/yönetici uçları, görevli/yönetici → müşteri uçları, görevli → yönetici ucu |
| 404 | Bulunamadı | Bilinmeyen yol, yanlış takip kodu veya numarası, `/api/takip/` (boş), `DELETE /api/sepet/abc` |
| 405 | Yöntem desteklenmiyor + `Allow` | `POST /api/saglik` (`GET`), `GET /api/giris` (`POST`), `PUT /api/sepet` (`GET, POST`), `GET /api/sepet/1` (`DELETE`), `POST /` (`GET`) |
| 409 | Durum çakışması | İkinci kabul/red, kabul edilmiş siparişi reddetme, teslim edilmiş kargoyu ilerletme, tekrar "teslim edilemedi" |

## Bilinen üretim hataları (testler `@Disabled`, beklenen doğru davranışla yazılmıştır)

1. **Kargo ücreti kayan nokta hatası** (`SiparisAkisiIT.tamUcKilogramSepetiIcinKargoUcreti95Tl`): 3 Sırt Çantası + 1 Termos tam 3,0 kg'dır (95 TL beklenir), ancak `Sepet.getAgirlikKg()` double toplamı `3.0000000000000004` verdiği için `Math.ceil` 4 kg'a yuvarlar ve 110 TL hesaplanır. Taramada 116 ürün kombinasyonu etkileniyor.
2. **Locale'e bağımlı küçük harfe çevirme** (`KonsolServisEntegrasyonIT.kullaniciAdiLocaleBagimsizBuyukKucukHarfeDuyarsizdir`): `HesapServisi` `toLowerCase()`'i `Locale.ROOT` olmadan kullanır; tr-TR JVM'de `I` → `ı` olur (`ISIK_1` kullanıcısı hiç giriş yapamaz, `girisYap("ISIK_1")` hatalı döner).
3. **Dosya tutamacı sızıntısı** (`VeriDeposuEntegrasyonIT.bozukDosyaSonradanSaglamKayitlaOnarilabilir`): `VeriDeposu.yukle()` içinde `new ObjectInputStream(Files.newInputStream(...))` yapıcısı bozuk başlıkta hata fırlatınca alttaki akış kapanmaz; Windows'ta sonraki `kaydet()` `AccessDeniedException` verir.

## Gözlemler (hata sayılmadı)

- Var olmayan sipariş/kargo numarası için görevli uçları 404 değil 400 döner (`IllegalArgumentException` → 400 eşlemesi); test mevcut davranışı belgeler.
- Hatalı giriş 401 değil 400 döner (görev tanımına uygun).
- Teslimde `teslimAlan` zorunludur; web ucu boş değeri varsayılan alıcı adına çevirmez (400).
