# E2E (Uctan Uca) Testleri - Selenium WebDriver

Selenium bir test **turu degil**, uctan uca (E2E / sistem) test **aracidir**. CI/CD hattinda en pahali
ve en sonda calisan otomasyon asamasidir: birim -> entegrasyon -> **E2E** -> AI agent.

Bu testler gercek Chrome tarayicisiyla, surec icinde kurulan gercek `WebSunucu` uzerinde calisir
(`index.html` + `uygulama.js` + JSON API + is mantigi). Hicbir sey taklit edilmez.

## Nasil calistirilir

```
mvn -B verify -Pe2e                      # headless (varsayilan)
mvn -B verify -Pe2e -DE2E_HEADLESS=false # gorunur Chrome penceresi
E2E_HEADLESS=false mvn -B verify -Pe2e   # ortam degiskeniyle (PowerShell: $env:E2E_HEADLESS="false")
mvn -B verify -Pe2e -Dit.test=TamIsAkisiIT   # tek sinif
```

* `-Pe2e` profili birim testleri atlar, failsafe ile `**/e2e/*IT.java` calistirir.
* Gereksinim: Google Chrome kurulu olmali. ChromeDriver'i Selenium Manager kendisi indirir (ilk calistirmada internet gerekir).
* `CDP implementation` uyarilari zararsizdir (Chrome surumu Selenium 4.27'den yeni); testleri etkilemez.
* Hata olursa ekran goruntusu `target/e2e-screenshots/` altina kaydedilir.

## Mimari

| Dosya (`src/test/java/tk/kargo/e2e/`) | Gorev |
|---|---|
| `TemelE2E` | `@BeforeEach`: yeni `WebSunucu(new KargoSistemi(), new HesapServisi()).baslat(0)` (rastgele port) + `ChromeDriver` (`--headless=new --window-size=1920,1080 --no-sandbox --disable-dev-shm-usage --disable-gpu`). `@AfterEach`: `driver.quit()` + `sunucu.durdur()`. Hata aninda ekran goruntusu. |
| `SayfaTaban` | Ortak yardimcilar: `mesaj` seridi bekleme (`basariBekle`/`hataBekle`), `yaz`, `tikla`, gorunurluk. |
| `LoginPage` | Giris formu, cikis, rol bolumlerinin (`musteriBolumu`, `gorevliBolumu`) gorunurlugu. |
| `MagazaPage` | Urun arama, sepet, siparis, Kargolarim (takip kodu), Bildirimler (teslim kodu), bakiye. |
| `GorevliPage` | Bekleyen siparisleri kabul/red, kargo ilerletme, teslim kodu ve teslim alan girisi. |
| `TakipPage` | Girissiz takip formu, sonuc alani, hareket listesi. |

Kurallar: `Thread.sleep` yok, implicit wait yok; yalnizca `WebDriverWait` + `ExpectedConditions`
(`visibilityOfElementLocated`, `textToBe`, `textToBePresentInElementLocated`, `numberOfElementsToBe`,
`invisibilityOfElementLocated`, `attributeContains`). Yokluk dogrulamasi `findElements(...).size() == 0`.
Her test kendi sunucusunu ve tarayicisini kurar; testler birbirinden bagimsizdir ve siradan etkilenmez.
Takip ve teslim kodlari (rastgele) arayuzden okunur: musterinin "Kargolarim" listesi (`kod: XXXXXX`) ve
"Bildirimlerim" (`Teslimat kodunuz: NNNN`) - gercek kullanici akisi.

## Senaryolar

| # | Sinif | Test | Dogrulanan |
|---|---|---|---|
| 1 | `GirisIT` | musteriGirisi | taha girisi: "Taha Goktug Karaca (MUSTERI)", bakiye 2500, magaza gorunur, gorevli bolumu gizli |
| 1 | `GirisIT` | gorevliGirisi / yoneticiGirisi | gorevli bolumu gorunur, musteri bolumu gizli |
| 1 | `GirisIT` | yanlisGiris (parametrik, 8 veri) | yanlis parola/kullanici/bos/bosluk: "Kullanici adi veya parola hatali." (hata sinifi), oturum acilmaz |
| 1 | `GirisIT` | bosAlanlar | bos formla giris hata verir |
| 1 | `GirisIT` | cikis / cikistanSonraYenileme | form geri gelir, bolumler gizlenir; yenilemede oturum kapali (cerez silinmis) |
| 2 | `MagazaIT` | urunArama | 3 urun; "Termos" 1 sonuc; olmayan urun 0; bos arama 3 |
| 2 | `MagazaIT` | sepeteEkleVeToplam | Termos 399 + kargo 65 = 464 |
| 2 | `MagazaIT` | cokluSepet | Termos+Kulaklik = 1198 + 65 = 1263; Termos x2 + Kulaklik = 1597 + 80 = 1677 |
| 2 | `MagazaIT` | sepettenCikar | kalem silinir, toplam 0 |
| 2 | `MagazaIT` | bosSepetSiparis | "Sepetiniz bos." hatasi, bakiye ayni |
| 2 | `MagazaIT` | kisaAdres | "Adres en az 20 harf icermeli.", sepet/bakiye korunur |
| 2 | `MagazaIT` | basariliSiparis | "S-101 siparisi alindi. Toplam 464 TL.", bakiye 2500 -> 2036, siparis listesi, bildirim |
| 3 | `TamIsAkisiIT` | tamIsAkisi | taha siparis -> cikis -> faruk kabul (TK-1003) -> taha takip kodu/teslim kodu -> girissiz takip (maskeli: `TK Ma****`, `Ta** Go**** Ka****`, `05*********`) -> ilerlet (Transferde, Dagitimda) -> yanlis teslim kodu hatasi -> dogru kod -> "Teslim edildi" -> takip ekraninda "Teslim edildi" (5 hareket) |
| 4 | `GorevliRedIT` | siparisReddiVeIade | red: kargo olusmaz, bakiye 2036 -> 2500, "Reddedildi", iade bildirimi |
| 5 | `GirissizTakipIT` | formGirissizGorunur | form giris yapmadan gorunur, sonuc gizli |
| 5 | `GirissizTakipIT` | yanlisKod / onceSonucSonraHata | TK-1001 yanlis kod hatasi; onceki sonuc gizlenir |
| 5 | `GirissizTakipIT` | dogruKod | TK-1001: "Transferde", 3 hareket, maskeli alici/telefon |
| 5 | `GirissizTakipIT` | gecersizFormat (parametrik, 7 veri) | `abc`, `TK-`, `TK-9999`, `1001`, `TK-1001-1`, harfli/bos kod: hata, sonuc gizli |
| 5 | `GirissizTakipIT` | bosNumara | "Takip numarasini girin" |
| 6 | `YetkiIT` | girissizGorunurluk | giris yokken musteri/gorevli bolumu gizli, giris+takip gorunur |
| 6 | `YetkiIT` | musteri/gorevli gorunurluk, rolDegisimi | rol bolumleri birbirini gostermez |
| 6 | `YetkiIT` | oturumsuzApi / musteriGorevliApiYetkisiz | tarayicidan fetch: 401 ve 403 |

Toplam: 41 test (6 sinif).

## Sorun giderme

* Zaman asimi: `TemelE2E.BEKLEME` (10 sn) yavas makinelerde artirilabilir.
* Gorunur modda sunucu/driver ayni sekilde kurulur; pencere kapanmadan once hatayi incelemek icin kisa bir kesme noktasi kullanin.
* `target/e2e-screenshots/<Sinif>-<test>-<zaman>.png`: basarisiz testin son ekrani.
