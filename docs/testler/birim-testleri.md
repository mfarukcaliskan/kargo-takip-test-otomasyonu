# Birim Testleri

Ders: Yazilim Dogrulama ve Gecerleme. Arac seti: JUnit 5, Mockito (strict stubs), AssertJ, Apache POI.
Calistirma: `mvn -q -B test` (yalnizca `*Test` siniflari; `integration`, `e2e`, `ai` paketleri haric).

Sonuc: **729 test calistirmasi, 0 hata, 0 basarisiz, 3 atlanan** (atlananlar bilinen hatalari belgeleyen `@Disabled` testlerdir).

## Test siniflari

| Sinif | Kapsam | Teknikler |
|---|---|---|
| `UcretHesaplayiciTest` | `50 + ceil(kg)*15`, gecerli aralik (0, 30] | sinir deger (0, 0.0001, 1, 1.0001, 2.0001, 29.9999, 30, 30.0001, NaN, +-Inf, -0.0, MIN_VALUE), esdeger sinif, `@CsvSource`, `@ValueSource`, `@MethodSource` |
| `UcretExcelTest` | `test-data/ucret-senaryolari.xlsx` satirlari | Excel kaynakli parametrik test (POI); dosya yoksa `IllegalStateException` |
| `KisiselBilgiMaskeleyiciTest` | ad / telefon / adres maskeleme | `@CsvSource`, `@NullAndEmptySource`, `@Nested` |
| `TakipBaglantisiTest` | `takip/TK-n` olusturma ve cozme | esdeger sinif, gecersiz girdiler |
| `CuzdanTest` | para yukleme, odeme, yetersiz bakiye, `int` tasmasi | tam esitlik / +-1 sinirlari |
| `EnvanterTest` | ekleme, cikarma, degistirilemez harita | sinir degerler |
| `SepetTest`, `SepetKalemiTest` | urun basina 20 adet, toplam 30 kg siniri | sinir degerler, atomiklik (reddedilen ekleme sepeti degistirmez) |
| `HesapTest` | sepet / cuzdan / envanter devri, parola | birim |
| `HesapServisiTest` | giris, kullanici adi 3-20, parola >= 4, ad >= 2 harf, telefon, rol kontrolleri | sinir deger, karar tablosu (rol x islem) |
| `HesapServisiMockTest` | sahte yonetici hesabi | Mockito `@Mock`, `verify`, `never()` |
| `KargoTest` | durum gecisleri, teslim kodu, basarisiz teslimat, sube teslimi, tercih | durum gecis testi, beyaz kutu (tum `throw` dallari), `@Nested` |
| `SiparisTest` | BEKLIYOR -> KABUL_EDILDI / REDDEDILDI | karar tablosu, `@EnumSource` |
| `IadeTalebiTest` | BEKLIYOR -> KARGODA -> TAMAMLANDI / REDDEDILDI | 4x3 gecis matrisi |
| `GonderiTalebiTest` | odeme tipine gore baslangic durumu, gecis matrisi | karar tablosu |
| `KargoSistemiTest` | siparis, odeme, kabul/red, iade, gonderi (karsi odeme), takip kodu, bildirim, rol kontrolleri, fis | `@Nested`, karar tablosu, sinir deger (adres 19/20 harf, bakiye tam esitlik), rollback dogrulamalari |
| `KargoSistemiMockTest` | `Hesap` sahteleriyle odeme etkilesimleri | Mockito `ArgumentCaptor`, `doThrow`, `verifyNoMoreInteractions` |
| `KargoFisiTest` | fis icerigi, sube / teslim satirlari, `kaydet` dogrulamasi | gercek nesne + Mockito `@Mock Kargo` |
| `HalkaAcikTakipGorunumuTest` | giris yapmadan takip ekraninda maskeleme | stdout yakalama |
| `JsonTest` | JSON yazici ve form ayristirici | kacis karakterleri, bos / null girdiler |
| `ModelSiniflariTest` | Kullanici alt siniflari, hareketler, enum basliklari | `@EnumSource` |
| `YerelAyarTest` | `toLowerCase()` yerel ayar duyarliligi | makine dilinden bagimsiz; bilinen hatalar `@Disabled` |
| `VeriDeposuTest` (genisletildi) | kayit / yukleme, bozuk dosya, gecici dosya | `@TempDir` (gercek `veri/kayit.dat`'a dokunmaz) |
| `KonsolUygulamasiTest` (genisletildi) | menu, hatali giris | stdin / stdout yonlendirme |
| `KargoAkisTest` | mevcut akis testi | degistirilmedi |

Yardimcilar (test degil): `TestYardimcisi`, `UcretSenaryolariUretici` (xlsx uretir; `main` metodu).

## Excel kaynakli veri

Dosya: `src/test/resources/test-data/ucret-senaryolari.xlsx` (sutunlar: `agirlik`, `beklenenUcret`, `aciklama`; `HATA` = `IllegalArgumentException` beklenir).
Yeniden uretmek icin: `mvn -q test-compile`, ardindan `UcretSenaryolariUretici` sinifini test siniflari ve POI ile calistirin
(`mvn dependency:build-classpath` ciktisi kullanilabilir). Kaynak dosya bulunamazsa `UcretExcelTest.oku` acik bir
`IllegalStateException` firlatir (bu davranis ayri bir testle dogrulanir).

## Teknik notlar

* Rastgele takip / teslim kodlari `kargo.getTakipKodu()` / `getTeslimKodu()` ile okunur; testler deterministiktir.
* Sube bekleme suresi icin `Kargo.subeyeVaris` alani yansima (reflection) ile ayarlanarak sinirlar test edilir.
* Mockito 5.18 (Byte Buddy) JDK 25'te `net.bytebuddy.experimental=true` ister; `TestYardimcisi` bunu statik blokta ayarlar (JDK 21'de zararsiz).
* Strict stubs acik oldugundan kullanilmayan stub bulunmaz (`UnnecessaryStubbingException`).

## Bulunan hatalar (testler `@Disabled`, uretim kodu degistirilmedi)

1. **Yerel ayar hatasi** (`HesapServisi.girisYap`, `kullaniciOlustur`; ayrica `KargoSistemi.iadeBul`, `gonderiBul`, `kargoBul`, `urunAra`):
   `toLowerCase()` / `toUpperCase()` `Locale.ROOT` olmadan cagriliyor. Turkce (tr-TR) makinede `ADMIN` -> `admın` olur ve giris basarisiz olur;
   `IPEK` kullanici adi olusturulamaz; `i-301` iade numarasi `İ-301` olur ve bulunamaz.
   Testler: `YerelAyarTest` (2 adet `@Disabled`).
2. **Sube bekleme suresi** (`Kargo.getSubeBeklemeBilgisi`): kalan sure `toHours()` ile kesildigi icin bitime 1 saatten az kaldiginda
   "0 gün kaldı" yazar (beklenen: "1 gün kaldı"). Test: `KargoTest.subeBeklemeSuresiBitimineDakikalarKalinca` (`@Disabled`).

## Bilincli olarak test edilmeyenler

* Swing arayuzu (`UygulamaPenceresi`, `GirisPenceresi`, `HaritaPaneli`, `ModernDugme`, `YuvarlakKart`, `UrunGorseli`, `ParolaGirisi`) ve `Main` siniflari.
* `WebSunucu` / `WebMain` (HTTP katmani; entegrasyon testi kapsamindadir).
* `KargoFisi.kaydet` basarili yolu (calisma dizinine `fisler/` yazar); yalnizca gecersiz giris dallari test edildi.
* `KonsolUygulamasi` menu akislarinin cogu (entegrasyon / e2e kapsami).
