package tk.kargo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("KargoSistemi: siparis, odeme, iade, gonderi, takip, bildirim is kurallari")
class KargoSistemiTest {
    private static final int ILK_BAKIYE = 2500;
    private static final int KULAKLIK_SIPARIS_TOPLAMI = 799 + 65;   // urun + kargo (0.4 kg -> 65 TL)

    private KargoSistemi sistem;
    private HesapServisi hesaplar;
    private Hesap musteri;
    private Hesap yonetici;
    private Gorevli gorevli;
    private Urun kulaklik;
    private Urun termos;

    @BeforeEach
    void hazirla() {
        sistem = new KargoSistemi();
        hesaplar = new HesapServisi();
        musteri = hesaplar.girisYap("taha", "fenerbahçe1907");
        yonetici = hesaplar.girisYap("admin", "admin123");
        gorevli = new Gorevli("Muhammed Faruk Çalışkan", "05000000003");
        kulaklik = sistem.getUrunler().get(0);
        termos = sistem.getUrunler().get(2);
    }

    // ---------------------------------------------------------------- yardimcilar

    private Siparis siparisVer() {
        musteri.sepeteEkle(kulaklik, 1);
        return sistem.sepettenSiparisOlustur(musteri, TestYardimcisi.ADRES);
    }

    private Kargo teslimEdilmisSiparisKargosu(Siparis siparis) {
        Kargo kargo = sistem.siparisKabulEt(gorevli, siparis.getNumara());
        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi(), kargo.getTeslimKodu());
        return kargo;
    }

    private Bildirim sonBildirim(Hesap hesap) {
        List<Bildirim> liste = sistem.bildirimleriGetir(hesap);
        return liste.get(liste.size() - 1);
    }

    private Hesap yeniMusteri(String kullanici, String telefon) {
        return TestYardimcisi.musteriOlustur(hesaplar, kullanici, telefon);
    }

    // ---------------------------------------------------------------- baslangic verisi

    @Nested
    @DisplayName("Baslangic verisi ve katalog")
    class Baslangic {
        @Test
        void ucUrunVeBesNoktaliRotaVardir() {
            assertEquals(3, sistem.getUrunler().size());
            assertEquals(5, sistem.getRota().size());
            assertEquals("TK Mağaza", sistem.getRota().get(0).getAd());
            assertEquals("Teslimat noktası", sistem.getRota().get(4).getAd());
        }

        @Test
        void katalogVeRotaDegistirilemez() {
            assertThrows(UnsupportedOperationException.class, () -> sistem.getUrunler().clear());
            assertThrows(UnsupportedOperationException.class, () -> sistem.getRota().clear());
        }

        @Test
        void iliskiliOrnekKargolarDurumlari() {
            assertEquals(KargoDurumu.TRANSFERDE, sistem.kargoBul("TK-1001").getDurum());
            assertEquals(KargoDurumu.KABUL_EDILDI, sistem.kargoBul("TK-1002").getDurum());
            assertEquals(2, sistem.kargolariGetir().size());
        }

        @Test
        void kargolariGetirListesiDegistirilemez() {
            assertThrows(UnsupportedOperationException.class, () -> sistem.kargolariGetir().clear());
        }

        @ParameterizedTest(name = "arama \"{0}\" -> {1} sonuc")
        @CsvSource({"kulak, 1", "ulak, 1", "ermos, 1", "t, 2", "yok, 0", "kulakli, 0"})
        void urunAramaAdinIcindeGecenMetniBulur(String arama, int adet) {
            assertEquals(adet, sistem.urunAra(arama).size());
        }

        @Test
        void aramaSonucuDogruUrunuDoner() {
            assertEquals(List.of(termos), sistem.urunAra(" ermos "));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  "})
        void bosAramaTumUrunleriDoner(String arama) {
            assertEquals(3, sistem.urunAra(arama).size());
        }
    }

    // ---------------------------------------------------------------- siparis olusturma

    @Nested
    @DisplayName("Sepetten siparis olusturma")
    class SiparisOlusturma {
        @Test
        void basariliSiparisBakiyeyiDusurSepetiBosaltirBildirimGonderir() {
            int bildirimOncesi = sistem.bildirimleriGetir(musteri).size();
            Siparis siparis = siparisVer();

            assertEquals("S-101", siparis.getNumara());
            assertEquals(SiparisDurumu.BEKLIYOR, siparis.getDurum());
            assertEquals(KULAKLIK_SIPARIS_TOPLAMI, siparis.getGenelToplam());
            assertEquals(65, siparis.getKargoUcreti());
            assertEquals(ILK_BAKIYE - KULAKLIK_SIPARIS_TOPLAMI, musteri.getBakiye());
            assertTrue(musteri.sepetBosMu());
            assertEquals(TestYardimcisi.ADRES, siparis.getAlici().getAdres());
            assertEquals(musteri.getTelefon(), siparis.getAlici().getTelefon());

            ParaHareketi hareket = musteri.getParaHareketleri().get(musteri.getParaHareketleri().size() - 1);
            assertEquals(-KULAKLIK_SIPARIS_TOPLAMI, hareket.getTutar());
            assertEquals("S-101 mağaza siparişi", hareket.getAciklama());

            assertEquals(bildirimOncesi + 1, sistem.bildirimleriGetir(musteri).size());
            assertEquals("S-101 siparişiniz alındı. Tutar: 864 TL. Görevli onayı bekleniyor.",
                sonBildirim(musteri).getMesaj());
        }

        @Test
        void siparisNumaralariArtar() {
            Siparis ilk = siparisVer();
            Siparis ikinci = siparisVer();
            assertEquals("S-101", ilk.getNumara());
            assertEquals("S-102", ikinci.getNumara());
        }

        @Test
        void adresKirpilirKaydedilir() {
            musteri.sepeteEkle(kulaklik, 1);
            Siparis siparis = sistem.sepettenSiparisOlustur(musteri, "  " + TestYardimcisi.ADRES + "  ");
            assertEquals(TestYardimcisi.ADRES, siparis.getAlici().getAdres());
        }

        @Test
        void bosSepetReddedilir() {
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> sistem.sepettenSiparisOlustur(musteri, TestYardimcisi.ADRES));
            assertEquals("Sepetiniz boş.", hata.getMessage());
            assertEquals(ILK_BAKIYE, musteri.getBakiye());
        }

        @Test
        void nullHesapReddedilir() {
            assertThrows(IllegalArgumentException.class, () -> sistem.sepettenSiparisOlustur(null, TestYardimcisi.ADRES));
        }

        @ParameterizedTest(name = "{0} rolu siparis veremez")
        @EnumSource(value = HesapRolu.class, names = {"GOREVLI", "YONETICI"})
        void musteriOlmayanSiparisVeremez(HesapRolu rol) {
            Hesap hesap = rol == HesapRolu.YONETICI ? yonetici : hesaplar.girisYap("faruk", "weghkraldır");
            hesap.sepeteEkle(kulaklik, 1);
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> sistem.sepettenSiparisOlustur(hesap, TestYardimcisi.ADRES));
            assertEquals("Bu işlem için müşteri girişi gerekli.", hata.getMessage());
            assertFalse(hesap.sepetBosMu(), "reddedilen siparis sepeti bosaltmamali");
            assertTrue(sistem.getSiparisler(yonetici).isEmpty());
        }

        @ParameterizedTest(name = "adres \"{0}\" ({1} harf)")
        @CsvSource(delimiter = '|', value = {
            "abcdefghijklmnopqrs|false",             // 19 harf
            "abcdefghijklmnopqrs 12345 67 /-|false", // 19 harf + rakam/isaret
            "abcdefghijklmnopqrst|true",             // tam 20 harf
            "abcdefghij klmnopqrst|true",            // 20 harf + bosluk
            "abcdefghijklmnopqrstu|true",
            "Kısa adres|false",
        })
        void adresEnAz20HarfIcermeli(String adres, boolean gecerli) {
            musteri.sepeteEkle(kulaklik, 1);
            if (gecerli) {
                assertDoesNotThrow(() -> sistem.sepettenSiparisOlustur(musteri, adres));
            } else {
                IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                    () -> sistem.sepettenSiparisOlustur(musteri, adres));
                assertEquals("Adres en az 20 harf içermeli.", hata.getMessage());
                assertFalse(musteri.sepetBosMu());
                assertEquals(ILK_BAKIYE, musteri.getBakiye());
            }
        }

        @Test
        void nullAdresReddedilir() {
            musteri.sepeteEkle(kulaklik, 1);
            assertThrows(IllegalArgumentException.class, () -> sistem.sepettenSiparisOlustur(musteri, null));
            assertEquals(ILK_BAKIYE, musteri.getBakiye());
        }

        @Test
        void yetersizBakiyedeSiparisOlusmazSepetVeBakiyeKorunur() {
            Hesap fakir = yeniMusteri("fakir", "05551230000");
            fakir.odemeYap(2000, "bosalt");
            fakir.sepeteEkle(kulaklik, 1);
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> sistem.sepettenSiparisOlustur(fakir, TestYardimcisi.ADRES));
            assertTrue(hata.getMessage().startsWith("Yetersiz bakiye. Gereken: 864 TL"), hata.getMessage());
            assertEquals(0, fakir.getBakiye());
            assertFalse(fakir.sepetBosMu());
            assertTrue(sistem.getSiparisler(yonetici).isEmpty());
            assertEquals(0, sistem.bildirimleriGetir(fakir).size());
        }

        @Test
        void bakiyeTamSiparisTutarinaEsitseSiparisBasarili() {
            Hesap tam = yeniMusteri("tam", "05551230001");        // 2000 TL
            tam.sepeteEkle(TestYardimcisi.urun(1935, 0.5), 1);    // 1935 + 65 = 2000
            Siparis siparis = sistem.sepettenSiparisOlustur(tam, TestYardimcisi.ADRES);
            assertEquals(2000, siparis.getGenelToplam());
            assertEquals(0, tam.getBakiye());
        }

        @Test
        void bakiyeSiparisTutarindanBirEksikseSiparisReddedilir() {
            Hesap eksik = yeniMusteri("eksik", "05551230002");    // 2000 TL
            eksik.sepeteEkle(TestYardimcisi.urun(1936, 0.5), 1);  // 2001 TL
            assertThrows(IllegalArgumentException.class, () -> sistem.sepettenSiparisOlustur(eksik, TestYardimcisi.ADRES));
            assertEquals(2000, eksik.getBakiye());
        }

        @Test
        void kargoUcretiSepetAgirligindanHesaplanir() {
            musteri.sepeteEkle(kulaklik, 3);   // 1.2 kg -> ceil 2 -> 80 TL
            Siparis siparis = sistem.sepettenSiparisOlustur(musteri, TestYardimcisi.ADRES);
            assertEquals(80, siparis.getKargoUcreti());
            assertEquals(799 * 3 + 80, siparis.getGenelToplam());
        }

        @Test
        void siparisListesiMusteriyeOzelYoneticiVeGorevliHepsiniGorur() {
            Hesap baska = yeniMusteri("baska", "05551230003");
            Siparis benim = siparisVer();
            baska.sepeteEkle(termos, 1);
            Siparis onun = sistem.sepettenSiparisOlustur(baska, TestYardimcisi.ADRES);

            assertEquals(List.of(benim), sistem.getSiparisler(musteri));
            assertEquals(List.of(onun), sistem.getSiparisler(baska));
            assertEquals(2, sistem.getSiparisler(yonetici).size());
            assertEquals(2, sistem.getSiparisler(hesaplar.girisYap("faruk", "weghkraldır")).size());
        }

        @Test
        void siparisListesiIcinOturumGerekir() {
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> sistem.getSiparisler(null));
            assertEquals("Önce giriş yapın.", hata.getMessage());
        }
    }

    // ---------------------------------------------------------------- siparis kabul / red

    @Nested
    @DisplayName("Siparis kabul / red (karar tablosu)")
    class SiparisKabulRed {
        @Test
        void kabulKargoOlustururTakipNumarasiBaglarVeBildirimGonderir() {
            Siparis siparis = siparisVer();
            Kargo kargo = sistem.siparisKabulEt(gorevli, siparis.getNumara());

            assertEquals("TK-1003", kargo.getTakipNumarasi());
            assertEquals(SiparisDurumu.KABUL_EDILDI, siparis.getDurum());
            assertEquals("TK-1003", siparis.getTakipNumarasi());
            assertEquals(KargoDurumu.KABUL_EDILDI, kargo.getDurum());
            assertEquals("Kulaklık x1", kargo.getIcerik());
            assertEquals(65, kargo.getUcret());
            assertEquals("TK Mağaza", kargo.getGonderici().getAd());
            assertEquals(musteri.getTelefon(), kargo.getAlici().getTelefon());
            assertEquals(kargo, sistem.kargoBul("TK-1003"));

            String mesaj = sonBildirim(musteri).getMesaj();
            assertThat(mesaj).startsWith("S-101 kabul edildi. Takip bağlantısı: takip/TK-1003.")
                .contains("Takip doğrulama kodunuz: " + kargo.getTakipKodu())
                .contains("Teslimat kodunuz: " + kargo.getTeslimKodu());
        }

        @Test
        void redUcretiTamIadeEderVeKargoOlusturmaz() {
            Siparis siparis = siparisVer();
            int kargoSayisi = sistem.kargolariGetir().size();
            sistem.siparisReddet(gorevli, siparis.getNumara());

            assertEquals(SiparisDurumu.REDDEDILDI, siparis.getDurum());
            assertEquals(ILK_BAKIYE, musteri.getBakiye());
            assertEquals(kargoSayisi, sistem.kargolariGetir().size());
            ParaHareketi son = musteri.getParaHareketleri().get(musteri.getParaHareketleri().size() - 1);
            assertEquals(KULAKLIK_SIPARIS_TOPLAMI, son.getTutar());
            assertEquals("S-101 iadesi", son.getAciklama());
            assertEquals("S-101 numaralı sipariş reddedildi. 864 TL iade edildi.", sonBildirim(musteri).getMesaj());
        }

        @ParameterizedTest(name = "{0} sonrasi {1} -> islem yapilabilir={2}")
        @CsvSource({
            "BEKLIYOR, kabul, true", "BEKLIYOR, red, true",
            "KABUL_EDILDI, kabul, false", "KABUL_EDILDI, red, false",
            "REDDEDILDI, kabul, false", "REDDEDILDI, red, false"})
        void kararTablosu(SiparisDurumu baslangic, String karar, boolean izinli) {
            Siparis siparis = siparisVer();
            if (baslangic == SiparisDurumu.KABUL_EDILDI) sistem.siparisKabulEt(gorevli, siparis.getNumara());
            if (baslangic == SiparisDurumu.REDDEDILDI) sistem.siparisReddet(gorevli, siparis.getNumara());
            int bakiye = musteri.getBakiye();
            int kargoSayisi = sistem.kargolariGetir().size();

            Runnable islem = karar.equals("kabul")
                ? () -> sistem.siparisKabulEt(gorevli, siparis.getNumara())
                : () -> sistem.siparisReddet(gorevli, siparis.getNumara());
            if (izinli) {
                assertDoesNotThrow(islem::run);
            } else {
                IllegalStateException hata = assertThrows(IllegalStateException.class, islem::run);
                assertEquals("Bu sipariş zaten işlem görmüş.", hata.getMessage());
                assertEquals(bakiye, musteri.getBakiye(), "tekrar islem para hareketi olusturmamali");
                assertEquals(kargoSayisi, sistem.kargolariGetir().size(), "tekrar islem kargo olusturmamali");
            }
        }

        @Test
        void olmayanSiparisBulunamaz() {
            assertEquals("Sipariş bulunamadı.",
                assertThrows(IllegalArgumentException.class, () -> sistem.siparisKabulEt(gorevli, "S-999")).getMessage());
            assertThrows(IllegalArgumentException.class, () -> sistem.siparisReddet(gorevli, "S-999"));
            assertThrows(IllegalArgumentException.class, () -> sistem.siparisReddet(gorevli, null));
        }

        @Test
        void gorevliOlmadanRedVeKabulYapilamaz() {
            Siparis siparis = siparisVer();
            assertEquals("Görevli gerekli.",
                assertThrows(IllegalArgumentException.class, () -> sistem.siparisReddet(null, siparis.getNumara())).getMessage());
            assertThrows(IllegalArgumentException.class, () -> sistem.siparisKabulEt(null, siparis.getNumara()));
            assertEquals(SiparisDurumu.BEKLIYOR, siparis.getDurum());
            assertEquals(2, sistem.kargolariGetir().size(), "kabul hatasi kargo birakmamali");
        }
    }

    // ---------------------------------------------------------------- teslim ve envanter

    @Nested
    @DisplayName("Kargo ilerletme, teslim kodu ve envanter")
    class KargoIlerletme {
        @Test
        void teslimEdilinceUrunlerEnvantereGirer() {
            Siparis siparis = siparisVer();
            assertEquals(0, musteri.getEnvanterAdet(kulaklik));
            Kargo kargo = teslimEdilmisSiparisKargosu(siparis);
            assertEquals(KargoDurumu.TESLIM_EDILDI, kargo.getDurum());
            assertEquals(1, musteri.getEnvanterAdet(kulaklik));
            assertEquals(musteri.getAd(), kargo.getTeslimAlan(), "teslim alan verilmezse alici adi kullanilir");
        }

        @Test
        void yanlisTeslimKoduTeslimiVeEnvanteriEtkilemez() {
            Siparis siparis = siparisVer();
            Kargo kargo = sistem.siparisKabulEt(gorevli, siparis.getNumara());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            String yanlis = kargo.getTeslimKodu().equals("0000") ? "1111" : "0000";
            assertThrows(IllegalArgumentException.class,
                () -> sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi(), yanlis));
            assertThrows(IllegalArgumentException.class,
                () -> sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi()));
            assertEquals(KargoDurumu.DAGITIMDA, kargo.getDurum());
            assertEquals(0, musteri.getEnvanterAdet(kulaklik));
        }

        @Test
        void teslimAlanAdiVerilirseKaydedilir() {
            Kargo kargo = sistem.siparisKabulEt(gorevli, siparisVer().getNumara());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi(), kargo.getTeslimKodu(), "Komşu Kişi");
            assertEquals("Komşu Kişi", kargo.getTeslimAlan());
        }

        @Test
        void gorevliOlmadanIlerletilemez() {
            assertEquals("Görevli gerekli.",
                assertThrows(IllegalArgumentException.class, () -> sistem.kargoIlerlet(null, "TK-1001")).getMessage());
        }

        @Test
        void bilinmeyenTakipNumarasiBulunamaz() {
            assertEquals("Takip numarası bulunamadı.",
                assertThrows(IllegalArgumentException.class, () -> sistem.kargoIlerlet(gorevli, "TK-9999")).getMessage());
            assertThrows(IllegalArgumentException.class, () -> sistem.kargoIlerlet(gorevli, null));
        }

        @Test
        void ilerletmeAliciyaDurumBildirimiGonderir() {
            int oncesi = sistem.bildirimleriGetir(musteri).size();
            sistem.kargoIlerlet(gorevli, "TK-1001");   // TRANSFERDE -> DAGITIMDA
            assertEquals(oncesi + 1, sistem.bildirimleriGetir(musteri).size());
            assertEquals("TK-1001: Dağıtımda", sonBildirim(musteri).getMesaj());
        }

        @Test
        void gondericiVeAliciAyniTelefondaysaTekBildirimGider() {
            Hesap hesap = yeniMusteri("ayni", "05551230004");
            Kargo kargo = sistem.kargoOlustur(gorevli, new Gonderici("Ayni Kişi", hesap.getTelefon()),
                new Alici("Ayni Kişi", hesap.getTelefon(), "Malatya"), "Kitap");
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            assertEquals(1, sistem.bildirimleriGetir(hesap).size());
        }

        @Test
        void gondericiVeAliciFarkliysaIkisineDeBildirimGider() {
            Hesap g = yeniMusteri("gonderen", "05551230005");
            Hesap a = yeniMusteri("alan", "05551230006");
            Kargo kargo = sistem.kargoOlustur(gorevli, new Gonderici("Gönderen", g.getTelefon()),
                new Alici("Alan Kişi", a.getTelefon(), "Malatya"), "Kitap");
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            assertEquals(1, sistem.bildirimleriGetir(g).size());
            assertEquals(1, sistem.bildirimleriGetir(a).size());
        }
    }

    // ---------------------------------------------------------------- basarisiz teslimat

    @Nested
    @DisplayName("Basarisiz teslimat ve yeniden dagitim")
    class BasarisizTeslimat {
        private Kargo dagitimdaKargo() {
            Kargo kargo = sistem.siparisKabulEt(gorevli, siparisVer().getNumara());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            return kargo;
        }

        @Test
        void tamAkisBasarisizYenidenDagitimVeTeslim() {
            Kargo kargo = dagitimdaKargo();
            sistem.teslimEdilemedi(gorevli, kargo.getTakipNumarasi(), "Alıcı evde yok");
            assertTrue(kargo.teslimatBasarisizMi());
            assertEquals("TK-1003: Teslim edilemedi. Neden: Alıcı evde yok", sonBildirim(musteri).getMesaj());
            assertThrows(IllegalStateException.class, () -> sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi(), kargo.getTeslimKodu()));
            assertEquals(0, musteri.getEnvanterAdet(kulaklik));

            sistem.yenidenDagitimaCikar(gorevli, kargo.getTakipNumarasi());
            assertFalse(kargo.teslimatBasarisizMi());
            assertEquals("TK-1003: Yeniden dağıtıma çıkarıldı", sonBildirim(musteri).getMesaj());

            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi(), kargo.getTeslimKodu());
            assertEquals(KargoDurumu.TESLIM_EDILDI, kargo.getDurum());
            assertEquals(1, kargo.getTeslimatDenemesi());
            assertEquals(1, musteri.getEnvanterAdet(kulaklik));
        }

        @Test
        void gorevliGerekir() {
            Kargo kargo = dagitimdaKargo();
            assertThrows(IllegalArgumentException.class, () -> sistem.teslimEdilemedi(null, kargo.getTakipNumarasi(), "Alıcı evde yok"));
            assertThrows(IllegalArgumentException.class, () -> sistem.yenidenDagitimaCikar(null, kargo.getTakipNumarasi()));
            assertFalse(kargo.teslimatBasarisizMi());
        }

        @Test
        void kisaNedenBildirimGondermez() {
            Kargo kargo = dagitimdaKargo();
            int oncesi = sistem.bildirimleriGetir(musteri).size();
            assertThrows(IllegalArgumentException.class, () -> sistem.teslimEdilemedi(gorevli, kargo.getTakipNumarasi(), "yok"));
            assertEquals(oncesi, sistem.bildirimleriGetir(musteri).size());
        }

        @Test
        void yenidenDagitimSadeceBasarisizKargoyaUygulanir() {
            Kargo kargo = dagitimdaKargo();
            assertThrows(IllegalStateException.class, () -> sistem.yenidenDagitimaCikar(gorevli, kargo.getTakipNumarasi()));
        }

        @Test
        void dagitimdaOlmayanKargodaTeslimEdilemediHatasi() {
            assertThrows(IllegalStateException.class, () -> sistem.teslimEdilemedi(gorevli, "TK-1002", "Alıcı evde yok"));
        }
    }

    // ---------------------------------------------------------------- teslimat tercihi

    @Nested
    @DisplayName("Teslimat tercihi ve subeden teslim")
    class TeslimatTercihi_ {
        private Kargo kabulEdilmisKargo() {
            return sistem.siparisKabulEt(gorevli, siparisVer().getNumara());
        }

        @Test
        void aliciSubedenTeslimiSecebilirRotaVeBildirimDegisir() {
            Kargo kargo = kabulEdilmisKargo();
            sistem.teslimatTercihiDegistir(musteri, kargo.getTakipNumarasi(), kargo.getTakipKodu(), TeslimatTercihi.SUBEDEN);
            assertEquals(TeslimatTercihi.SUBEDEN, kargo.getTeslimatTercihi());
            assertEquals("Malatya teslim şubesi", sistem.getRota(kargo).get(3).getAd());
            assertEquals("TK-1003: Teslimat tercihi: Şubeden alacağım", sonBildirim(musteri).getMesaj());
        }

        @Test
        void adreseTeslimRotasiVarsayilanRotadir() {
            Kargo kargo = kabulEdilmisKargo();
            assertSame(sistem.getRota(), sistem.getRota(kargo));
        }

        @Test
        void ayniTercihYenidenSecilinceBildirimGonderilmez() {
            Kargo kargo = kabulEdilmisKargo();
            int oncesi = sistem.bildirimleriGetir(musteri).size();
            sistem.teslimatTercihiDegistir(musteri, kargo.getTakipNumarasi(), kargo.getTakipKodu(), TeslimatTercihi.ADRESE);
            assertEquals(oncesi, sistem.bildirimleriGetir(musteri).size());
        }

        @Test
        void dagitimdanSonraTercihDegistirilemez() {
            Kargo kargo = kabulEdilmisKargo();
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            assertThrows(IllegalStateException.class,
                () -> sistem.teslimatTercihiDegistir(musteri, kargo.getTakipNumarasi(), kargo.getTakipKodu(), TeslimatTercihi.SUBEDEN));
            assertEquals(TeslimatTercihi.ADRESE, kargo.getTeslimatTercihi());
        }

        @Test
        void yanlisTakipKoduIleTercihDegistirilemez() {
            Kargo kargo = kabulEdilmisKargo();
            assertThrows(IllegalArgumentException.class,
                () -> sistem.teslimatTercihiDegistir(musteri, kargo.getTakipNumarasi(), "000000".equals(kargo.getTakipKodu()) ? "111111" : "000000", TeslimatTercihi.SUBEDEN));
        }

        @ParameterizedTest(name = "{0} tercihi degistiremez")
        @EnumSource(value = HesapRolu.class, names = {"GOREVLI", "YONETICI"})
        void yalnizcaMusteriTercihDegistirir(HesapRolu rol) {
            Kargo kargo = kabulEdilmisKargo();
            Hesap hesap = rol == HesapRolu.YONETICI ? yonetici : hesaplar.girisYap("faruk", "weghkraldır");
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> sistem.teslimatTercihiDegistir(hesap, kargo.getTakipNumarasi(), kargo.getTakipKodu(), TeslimatTercihi.SUBEDEN));
            assertEquals("Bu işlem için müşteri girişi gerekli.", hata.getMessage());
        }

        @Test
        void gondericiAliciOlmadigiIcinTercihDegistiremez() {
            Hesap alici = yeniMusteri("alan", "05551230006");
            musteri.envantereEkle(kulaklik, 1);
            GonderiTalebi talep = sistem.gonderiTalebiOlustur(musteri, alici, kulaklik, 1, TestYardimcisi.ADRES, OdemeTipi.GONDERICI);
            Kargo kargo = sistem.gonderiKabulEt(gorevli, talep.getNumara());
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> sistem.teslimatTercihiDegistir(musteri, kargo.getTakipNumarasi(), kargo.getTakipKodu(), TeslimatTercihi.SUBEDEN));
            assertEquals("Teslimat tercihini yalnızca alıcı değiştirebilir.", hata.getMessage());
            assertDoesNotThrow(() -> sistem.teslimatTercihiDegistir(alici, kargo.getTakipNumarasi(), kargo.getTakipKodu(), TeslimatTercihi.SUBEDEN));
        }

        @Test
        void subedenTeslimTamAkis() {
            Kargo kargo = kabulEdilmisKargo();
            sistem.teslimatTercihiDegistir(musteri, kargo.getTakipNumarasi(), kargo.getTakipKodu(), TeslimatTercihi.SUBEDEN);
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());

            assertEquals("Şubede bekliyor", kargo.getGorunenDurum());
            assertThat(sonBildirim(musteri).getMesaj())
                .startsWith("TK-1003: Şubede bekliyor. 3 gün kaldı · Son alım: ");
            assertThrows(IllegalStateException.class,
                () -> sistem.teslimEdilemedi(gorevli, kargo.getTakipNumarasi(), "Alıcı evde yok"));

            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi(), kargo.getTeslimKodu());
            assertEquals(KargoDurumu.TESLIM_EDILDI, kargo.getDurum());
            assertEquals("Şubeden teslim", sistem.getRota(kargo).get(kargo.getKonumSirasi()).getAd());
            assertEquals(1, musteri.getEnvanterAdet(kulaklik));
        }
    }

    // ---------------------------------------------------------------- takip / erisim

    @Nested
    @DisplayName("Takip numarasi, takip kodu ve erisim kontrolu")
    class Takip {
        @Test
        void musteriKendiKargosunuDogruKodlaBulur() {
            Kargo kargo = sistem.kargoBul("TK-1001");
            assertSame(kargo, sistem.kargoBul(musteri, "TK-1001", kargo.getTakipKodu()));
        }

        @Test
        void takipNumarasiKirpilirVeBuyukHarfeCevrilir() {
            assertSame(sistem.kargoBul("TK-1001"), sistem.kargoBul("  tk-1001 "));
        }

        @Test
        void yanlisTakipKoduReddedilir() {
            Kargo kargo = sistem.kargoBul("TK-1001");
            String yanlis = kargo.getTakipKodu().equals("000000") ? "111111" : "000000";
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> sistem.kargoBul(musteri, "TK-1001", yanlis));
            assertEquals("Takip doğrulama kodu hatalı.", hata.getMessage());
        }

        @Test
        void nullTakipKoduMusteriIcinReddedilir() {
            assertThrows(IllegalArgumentException.class, () -> sistem.kargoBul(musteri, "TK-1001", null));
        }

        @Test
        void baskasininKargosunaMusteriErisemez() {
            Kargo baskasi = sistem.kargoBul("TK-1002");
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> sistem.kargoBul(musteri, "TK-1002", baskasi.getTakipKodu()));
            assertEquals("Bu kargo hesabınıza ait değil.", hata.getMessage());
        }

        @Test
        void gorevliVeYoneticiKodOlmadanHerKargoyuGorur() {
            Hesap gorevliHesabi = hesaplar.girisYap("faruk", "weghkraldır");
            assertNotNull(sistem.kargoBul(gorevliHesabi, "TK-1002", null));
            assertNotNull(sistem.kargoBul(yonetici, "TK-1001", "yanlis"));
        }

        @Test
        void oturumsuzKargoBulunamaz() {
            assertEquals("Önce giriş yapın.",
                assertThrows(IllegalArgumentException.class, () -> sistem.kargoBul(null, "TK-1001", "123456")).getMessage());
        }

        @ParameterizedTest(name = "\"{0}\" bulunamaz")
        @NullAndEmptySource
        @ValueSource(strings = {"TK-9999", "TK-", "1001", "TK 1001"})
        void olmayanTakipNumarasi(String numara) {
            assertEquals("Takip numarası bulunamadı.",
                assertThrows(IllegalArgumentException.class, () -> sistem.kargoBul(numara)).getMessage());
        }

        @Test
        void takipBilgisiBaglantiVeKoduIcerir() {
            Kargo kargo = sistem.kargoBul("TK-1001");
            assertEquals("Bağlantı: takip/TK-1001  ·  Doğrulama kodu: " + kargo.getTakipKodu(),
                sistem.takipBilgisi(musteri, "TK-1001"));
            assertThrows(IllegalArgumentException.class, () -> sistem.takipBilgisi(musteri, "TK-1002"));
        }

        @Nested
        @DisplayName("Girissiz takip (baglanti + 6 haneli kod)")
        class Girissiz {
            @Test
            void dogruBaglantiVeKodlaKargoDoner() {
                Kargo kargo = sistem.kargoBul("TK-1001");
                assertSame(kargo, sistem.girissizTakip("takip/TK-1001", kargo.getTakipKodu()));
            }

            @Test
            void kodKirpilir() {
                Kargo kargo = sistem.kargoBul("TK-1001");
                assertSame(kargo, sistem.girissizTakip("TAKIP/tk-1001", "  " + kargo.getTakipKodu() + " "));
            }

            @ParameterizedTest(name = "baglanti \"{0}\"")
            @CsvSource(nullValues = "NULL", value = {"NULL", "''", "takip/XX-1", "takip/TK-9999", "baglanti"})
            void gecersizVeyaOlmayanBaglantiAyniGenelHatayiVerir(String baglanti) {
                IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                    () -> sistem.girissizTakip(baglanti, "123456"));
                assertEquals("Takip bağlantısı veya doğrulama kodu hatalı.", hata.getMessage());
            }

            @Test
            void yanlisKodVeOlmayanKargoAyniMesajiVerirBilgiSizdirmaz() {
                Kargo kargo = sistem.kargoBul("TK-1001");
                String yanlis = kargo.getTakipKodu().equals("000000") ? "111111" : "000000";
                String yanlisKod = assertThrows(IllegalArgumentException.class,
                    () -> sistem.girissizTakip("takip/TK-1001", yanlis)).getMessage();
                String olmayan = assertThrows(IllegalArgumentException.class,
                    () -> sistem.girissizTakip("takip/TK-9999", yanlis)).getMessage();
                assertEquals(olmayan, yanlisKod);
            }

            @Test
            void nullKodReddedilir() {
                assertThrows(IllegalArgumentException.class, () -> sistem.girissizTakip("takip/TK-1001", null));
            }

            @ParameterizedTest(name = "kod uzunlugu degistirilmis \"{0}\"")
            @ValueSource(strings = {"", "12345", "1234567", "abcdef"})
            void bicimiBozukKodReddedilir(String kod) {
                assertThrows(IllegalArgumentException.class, () -> sistem.girissizTakip("takip/TK-1001", kod));
            }
        }
    }

    // ---------------------------------------------------------------- kargo listesi

    @Nested
    class KargoListeleme {
        @Test
        void musteriYalnizcaKendiKargolariniGorur() {
            List<Kargo> liste = sistem.kargolariGetir(musteri);
            assertEquals(1, liste.size());
            assertEquals("TK-1001", liste.get(0).getTakipNumarasi());
        }

        @ParameterizedTest(name = "{0} tum kargolari gorur")
        @EnumSource(value = HesapRolu.class, names = {"GOREVLI", "YONETICI"})
        void personelHepsiniGorur(HesapRolu rol) {
            Hesap hesap = rol == HesapRolu.YONETICI ? yonetici : hesaplar.girisYap("faruk", "weghkraldır");
            assertEquals(2, sistem.kargolariGetir(hesap).size());
        }

        @Test
        void oturumGerekir() {
            assertThrows(IllegalArgumentException.class, () -> sistem.kargolariGetir((Hesap) null));
        }

        @Test
        void kargoOlusturEksikBilgiyiReddeder() {
            Gonderici g = new Gonderici("Ali Veli", "05551112233");
            Alici a = new Alici("Ayşe Yılmaz", "05554445566", "Malatya");
            assertEquals("Kargo bilgileri eksik.",
                assertThrows(IllegalArgumentException.class, () -> sistem.kargoOlustur(null, g, a, "Kitap")).getMessage());
            assertThrows(IllegalArgumentException.class, () -> sistem.kargoOlustur(gorevli, null, a, "Kitap"));
            assertThrows(IllegalArgumentException.class, () -> sistem.kargoOlustur(gorevli, g, null, "Kitap"));
            assertThrows(IllegalArgumentException.class, () -> sistem.kargoOlustur(gorevli, g, a, null));
            assertThrows(IllegalArgumentException.class, () -> sistem.kargoOlustur(gorevli, g, a, "   "));
            assertEquals(2, sistem.kargolariGetir().size());
        }

        @Test
        void kargoOlusturVarsayilanAgirlikYarimKgDir() {
            Kargo kargo = sistem.kargoOlustur(gorevli, new Gonderici("Ali Veli", "05551112233"),
                new Alici("Ayşe Yılmaz", "05554445566", "Malatya"), "  Kitap  ");
            assertEquals(0.5, kargo.getAgirlikKg(), 0.0);
            assertEquals(65, kargo.getUcret());
            assertEquals("Kitap", kargo.getIcerik());
            assertThat(kargo.getTeslimKodu()).matches("[0-9]{4}");
            assertThat(kargo.getTakipKodu()).matches("[0-9]{6}");
            assertEquals("TK-1003", kargo.getTakipNumarasi());
        }

        @Test
        void agirlikSiniriKargoOlusturmadaDaUygulanir() {
            Gonderici g = new Gonderici("Ali Veli", "05551112233");
            Alici a = new Alici("Ayşe Yılmaz", "05554445566", "Malatya");
            assertEquals(500, sistem.kargoOlustur(gorevli, g, a, "Ağır", 30).getUcret());
            assertThrows(IllegalArgumentException.class, () -> sistem.kargoOlustur(gorevli, g, a, "Çok ağır", 30.0001));
        }

        @Test
        void kargoOlusturulamayincaNumaraSayaciIlerlemez() {
            Gonderici g = new Gonderici("Ali Veli", "05551112233");
            Alici a = new Alici("Ayşe Yılmaz", "05554445566", "Malatya");
            assertThrows(IllegalArgumentException.class, () -> sistem.kargoOlustur(gorevli, g, a, "Ağır", 31));
            Kargo kargo = sistem.kargoOlustur(gorevli, g, a, "Kitap");
            assertEquals("TK-1003", kargo.getTakipNumarasi());
        }
    }

    // ---------------------------------------------------------------- iade

    @Nested
    @DisplayName("Iade talebi (karar tablosu)")
    class Iade {
        private Siparis teslimEdilmis() {
            Siparis siparis = siparisVer();
            teslimEdilmisSiparisKargosu(siparis);
            return siparis;
        }

        @Test
        void gecerliIadeTalebiUrunuEnvanterdenCikarirVeBildirimGonderir() {
            Siparis siparis = teslimEdilmis();
            IadeTalebi iade = sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "  Ürün hasarlı geldi ");
            assertEquals("I-301", iade.getNumara());
            assertEquals(IadeDurumu.BEKLIYOR, iade.getDurum());
            assertEquals("Ürün hasarlı geldi", iade.getNeden());
            assertEquals(0, musteri.getEnvanterAdet(kulaklik));
            assertEquals("I-301 iade talebiniz alındı. Görevli onayı bekleniyor.", sonBildirim(musteri).getMesaj());
            assertEquals(List.of(iade), sistem.getIadeler(musteri));
        }

        @Test
        void teslimEdilmemisSiparisIadeEdilemez() {
            Siparis siparis = siparisVer();
            IllegalStateException hata = assertThrows(IllegalStateException.class,
                () -> sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı"));
            assertEquals("Yalnızca teslim edilmiş sipariş iade edilebilir.", hata.getMessage());
            sistem.siparisKabulEt(gorevli, siparis.getNumara());   // kabul edildi ama yolda
            assertThrows(IllegalStateException.class, () -> sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı"));
        }

        @ParameterizedTest(name = "neden \"{0}\" gecerli={1}")
        @CsvSource(nullValues = "NULL", value = {
            "NULL, false", "'', false", "abcd, false", "'a b c d', false", "'ab12 cd', false",
            "abcde, true", "'a b c d e', true", "'Ürün hasarlı', true"})
        void iadeNedeniEnAzBesHarfIcermeli(String neden, boolean gecerli) {
            Siparis siparis = teslimEdilmis();
            if (gecerli) {
                assertDoesNotThrow(() -> sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), neden));
            } else {
                IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                    () -> sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), neden));
                assertEquals("İade nedenini en az 5 harfle yazın.", hata.getMessage());
                assertEquals(1, musteri.getEnvanterAdet(kulaklik), "reddedilen talep envanteri degistirmemeli");
            }
        }

        @Test
        void baskasininSiparisiIadeEdilemez() {
            Siparis siparis = teslimEdilmis();
            Hesap baska = yeniMusteri("baska", "05551230010");
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> sistem.iadeTalebiOlustur(baska, siparis.getNumara(), "Ürün hasarlı"));
            assertEquals("Bu sipariş hesabınıza ait değil.", hata.getMessage());
        }

        @ParameterizedTest(name = "{0} iade talebi olusturamaz")
        @EnumSource(value = HesapRolu.class, names = {"GOREVLI", "YONETICI"})
        void musteriOlmayanIadeTalebiOlusturamaz(HesapRolu rol) {
            Siparis siparis = teslimEdilmis();
            Hesap hesap = rol == HesapRolu.YONETICI ? yonetici : hesaplar.girisYap("faruk", "weghkraldır");
            assertEquals("Bu işlem için müşteri girişi gerekli.",
                assertThrows(IllegalArgumentException.class,
                    () -> sistem.iadeTalebiOlustur(hesap, siparis.getNumara(), "Ürün hasarlı")).getMessage());
            assertThrows(IllegalArgumentException.class, () -> sistem.getIadeler(hesap));
        }

        @Test
        void ayniSiparisIcinIkinciTalepOlusmaz() {
            Siparis siparis = teslimEdilmis();
            sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı");
            musteri.envantereEkle(kulaklik, 1);   // ikinci talebin envanter engeline takilmamasi icin
            IllegalStateException hata = assertThrows(IllegalStateException.class,
                () -> sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı"));
            assertEquals("Bu sipariş için iade talebi zaten var.", hata.getMessage());
        }

        @Test
        void urunlerEnvanterdeDegilseIadeEdilemez() {
            Siparis siparis = teslimEdilmis();
            musteri.envanterdenCikar(kulaklik, 1);   // urun baska yere gonderildi
            IllegalStateException hata = assertThrows(IllegalStateException.class,
                () -> sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı"));
            assertEquals("İade için ürünlerin tamamı envanterinizde olmalı.", hata.getMessage());
        }

        @Test
        void kismenEnvanterdeOlanUrunlerdeHicbirUrunCikarilmaz() {
            musteri.sepeteEkle(kulaklik, 1);
            musteri.sepeteEkle(termos, 1);
            Siparis siparis = sistem.sepettenSiparisOlustur(musteri, TestYardimcisi.ADRES);
            teslimEdilmisSiparisKargosu(siparis);
            musteri.envanterdenCikar(termos, 1);
            assertThrows(IllegalStateException.class, () -> sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı"));
            assertEquals(1, musteri.getEnvanterAdet(kulaklik), "atomik olmali: kulaklik envanterde kalmali");
        }

        @Test
        void olmayanSiparisIcinIade() {
            assertEquals("Sipariş bulunamadı.",
                assertThrows(IllegalArgumentException.class, () -> sistem.iadeTalebiOlustur(musteri, "S-999", "Ürün hasarlı")).getMessage());
        }

        @Test
        void iadeKabulIadeKargosuOlusturur() {
            Siparis siparis = teslimEdilmis();
            IadeTalebi iade = sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı");
            Kargo kargo = sistem.iadeKabulEt(gorevli, iade.getNumara());

            assertEquals(IadeDurumu.KARGODA, iade.getDurum());
            assertEquals(kargo.getTakipNumarasi(), iade.getTakipNumarasi());
            assertTrue(sistem.iadeKargosuMu(kargo));
            assertEquals(KargoDurumu.KABUL_EDILDI, kargo.getDurum());
            assertEquals(musteri.getTelefon(), kargo.getGonderici().getTelefon());
            assertEquals("TK Mağaza İade Birimi", kargo.getAlici().getAd());
            assertThat(kargo.getIcerik()).startsWith("İade S-101: Kulaklık x1");
            assertEquals("Müşteri iade noktası", sistem.getRota(kargo).get(0).getAd());
            assertEquals("TK Mağaza iade birimi", sistem.getRota(kargo).get(4).getAd());
            assertThat(sonBildirim(musteri).getMesaj())
                .startsWith("I-301 onaylandı. Dönüş takip bağlantısı: takip/" + kargo.getTakipNumarasi())
                .contains("Takip kodu: " + kargo.getTakipKodu());
        }

        @Test
        void iadeKargosuTeslimEdilinceParaIadeEdilirKodGerekmeden() {
            Siparis siparis = teslimEdilmis();
            int bakiye = musteri.getBakiye();
            IadeTalebi iade = sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı");
            Kargo kargo = sistem.iadeKabulEt(gorevli, iade.getNumara());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());   // iade kargosunda kod otomatik

            assertEquals(KargoDurumu.TESLIM_EDILDI, kargo.getDurum());
            assertEquals(IadeDurumu.TAMAMLANDI, iade.getDurum());
            assertEquals(bakiye + KULAKLIK_SIPARIS_TOPLAMI, musteri.getBakiye());
            assertEquals(ILK_BAKIYE, musteri.getBakiye());
            assertEquals(0, musteri.getEnvanterAdet(kulaklik), "iade edilen urun geri gelmemeli");
            assertThat(sistem.bildirimleriGetir(musteri))
                .anyMatch(b -> b.getMesaj().contains("I-301 tamamlandı. 864 TL cüzdanınıza iade edildi."));
        }

        @Test
        void iadeReddiUrunleriEnvantereGeriVerir() {
            Siparis siparis = teslimEdilmis();
            IadeTalebi iade = sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı");
            sistem.iadeReddet(gorevli, iade.getNumara());
            assertEquals(IadeDurumu.REDDEDILDI, iade.getDurum());
            assertEquals(1, musteri.getEnvanterAdet(kulaklik));
            assertEquals("I-301 reddedildi. Ürünler envanterinize döndü.", sonBildirim(musteri).getMesaj());
            assertEquals(ILK_BAKIYE - KULAKLIK_SIPARIS_TOPLAMI, musteri.getBakiye(), "red para iadesi yapmaz");
        }

        @ParameterizedTest(name = "{0} sonrasi {1} -> izinli={2}")
        @CsvSource({"BEKLIYOR, kabul, true", "BEKLIYOR, red, true",
            "KARGODA, kabul, false", "KARGODA, red, false",
            "REDDEDILDI, kabul, false", "REDDEDILDI, red, false"})
        void iadeKararTablosu(IadeDurumu baslangic, String karar, boolean izinli) {
            Siparis siparis = teslimEdilmis();
            IadeTalebi iade = sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı");
            if (baslangic == IadeDurumu.KARGODA) sistem.iadeKabulEt(gorevli, iade.getNumara());
            if (baslangic == IadeDurumu.REDDEDILDI) sistem.iadeReddet(gorevli, iade.getNumara());
            Runnable islem = karar.equals("kabul")
                ? () -> sistem.iadeKabulEt(gorevli, iade.getNumara())
                : () -> sistem.iadeReddet(gorevli, iade.getNumara());
            if (izinli) {
                assertDoesNotThrow(islem::run);
            } else {
                assertEquals("İade onay beklemiyor.", assertThrows(IllegalStateException.class, islem::run).getMessage());
            }
        }

        @Test
        void iadeNumarasiKirpilirVeBuyukHarfeCevrilir() {
            Siparis siparis = teslimEdilmis();
            IadeTalebi iade = sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı");
            java.util.Locale eski = java.util.Locale.getDefault();
            try {
                java.util.Locale.setDefault(java.util.Locale.ENGLISH);
                assertDoesNotThrow(() -> sistem.iadeReddet(gorevli, " " + iade.getNumara().toLowerCase(java.util.Locale.ROOT) + " "));
            } finally {
                java.util.Locale.setDefault(eski);
            }
        }

        @Test
        void bulunamayanIadeVeGorevlisizRed() {
            assertEquals("İade talebi bulunamadı.",
                assertThrows(IllegalArgumentException.class, () -> sistem.iadeKabulEt(gorevli, "I-999")).getMessage());
            assertThrows(IllegalArgumentException.class, () -> sistem.iadeReddet(gorevli, null));
            assertEquals("Görevli gerekli.",
                assertThrows(IllegalArgumentException.class, () -> sistem.iadeReddet(null, "I-301")).getMessage());
        }
    }

    // ---------------------------------------------------------------- gonderi talepleri

    @Nested
    @DisplayName("Gonderi talepleri ve karsi odeme")
    class Gonderi {
        private Hesap alici;

        @BeforeEach
        void aliciHazirla() {
            alici = yeniMusteri("alan", "05551230006");   // 2000 TL
            musteri.envantereEkle(kulaklik, 3);
        }

        private GonderiTalebi talep(OdemeTipi tip) {
            return sistem.gonderiTalebiOlustur(musteri, alici, kulaklik, 1, TestYardimcisi.ADRES, tip);
        }

        @Test
        void gondericiOderseUcretHemenTahsilEdilirGorevliOnayinaGider() {
            GonderiTalebi talep = talep(OdemeTipi.GONDERICI);
            assertEquals("G-201", talep.getNumara());
            assertEquals(GonderiDurumu.GOREVLI_ONAYI, talep.getDurum());
            assertEquals(65, talep.getUcret());
            assertEquals(ILK_BAKIYE - 65, musteri.getBakiye());
            assertEquals(2000, alici.getBakiye());
            assertEquals(2, musteri.getEnvanterAdet(kulaklik), "urun envanterden dusmeli");
            assertEquals("G-201: Kulaklık x1 gönderisi. Görevli onayı bekliyor. Ücret: 65 TL (Gönderici öder).",
                sonBildirim(alici).getMesaj());
        }

        @Test
        void aliciOderseOdemeAliciOnaylayanaKadarYapilmaz() {
            GonderiTalebi talep = talep(OdemeTipi.ALICI);
            assertEquals(GonderiDurumu.ALICI_ONAYI, talep.getDurum());
            assertEquals(ILK_BAKIYE, musteri.getBakiye());
            assertEquals(2000, alici.getBakiye());
            assertEquals(2, musteri.getEnvanterAdet(kulaklik));
            assertThat(sonBildirim(alici).getMesaj()).contains("Alıcı onayı bekliyor").contains("(Alıcı öder)");
        }

        @Test
        void aliciOnayiParayiAlicidanTahsilEderVeGondericiyiBilgilendirir() {
            GonderiTalebi talep = talep(OdemeTipi.ALICI);
            sistem.aliciOnayla(alici, talep.getNumara());
            assertEquals(GonderiDurumu.GOREVLI_ONAYI, talep.getDurum());
            assertEquals(2000 - 65, alici.getBakiye());
            assertEquals("G-201 alıcı tarafından onaylandı.", sonBildirim(musteri).getMesaj());
        }

        @Test
        void aliciRedUrunuGondericiyeGeriVerirParaAlinmaz() {
            GonderiTalebi talep = talep(OdemeTipi.ALICI);
            sistem.aliciReddet(alici, talep.getNumara());
            assertEquals(GonderiDurumu.REDDEDILDI, talep.getDurum());
            assertEquals(3, musteri.getEnvanterAdet(kulaklik));
            assertEquals(2000, alici.getBakiye());
            assertEquals(ILK_BAKIYE, musteri.getBakiye());
            assertEquals("G-201 alıcı tarafından reddedildi. Ürün envantere döndü.", sonBildirim(musteri).getMesaj());
        }

        @Test
        void baskasiAliciOnaylayamazVeReddedemez() {
            GonderiTalebi talep = talep(OdemeTipi.ALICI);
            assertEquals("Bu gönderi size ait değil.",
                assertThrows(IllegalArgumentException.class, () -> sistem.aliciOnayla(musteri, talep.getNumara())).getMessage());
            assertThrows(IllegalArgumentException.class, () -> sistem.aliciReddet(musteri, talep.getNumara()));
            assertEquals(GonderiDurumu.ALICI_ONAYI, talep.getDurum());
        }

        @Test
        void aliciOnayiGerektirmeyenGonderiOnaylanamaz() {
            GonderiTalebi talep = talep(OdemeTipi.GONDERICI);
            assertEquals("Alıcı onayı bekleyen gönderi yok.",
                assertThrows(IllegalStateException.class, () -> sistem.aliciOnayla(alici, talep.getNumara())).getMessage());
            assertThrows(IllegalStateException.class, () -> sistem.aliciReddet(alici, talep.getNumara()));
            assertEquals(2000, alici.getBakiye());
        }

        @Test
        void aliciOnayiIkiKezParaCekmez() {
            GonderiTalebi talep = talep(OdemeTipi.ALICI);
            sistem.aliciOnayla(alici, talep.getNumara());
            assertThrows(IllegalStateException.class, () -> sistem.aliciOnayla(alici, talep.getNumara()));
            assertEquals(2000 - 65, alici.getBakiye());
        }

        @Test
        void aliciBakiyesiYetmezseOnayBasarisizDurumKorunur() {
            GonderiTalebi talep = talep(OdemeTipi.ALICI);
            alici.odemeYap(2000 - 64, "bosalt");   // 64 TL kaldi, ucret 65
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> sistem.aliciOnayla(alici, talep.getNumara()));
            assertThat(hata.getMessage()).startsWith("Yetersiz bakiye. Gereken: 65 TL, mevcut: 64 TL");
            assertEquals(GonderiDurumu.ALICI_ONAYI, talep.getDurum());
            assertEquals(64, alici.getBakiye());
        }

        @Test
        void aliciBakiyesiTamUcretKadarsaOnayBasarili() {
            GonderiTalebi talep = talep(OdemeTipi.ALICI);
            alici.odemeYap(2000 - 65, "bosalt");
            sistem.aliciOnayla(alici, talep.getNumara());
            assertEquals(0, alici.getBakiye());
        }

        @Test
        void gondericiBakiyesiYetmezseTalepOlusmazUrunKorunur() {
            musteri.odemeYap(ILK_BAKIYE - 64, "bosalt");   // 64 TL
            assertThrows(IllegalArgumentException.class, () -> talep(OdemeTipi.GONDERICI));
            assertEquals(3, musteri.getEnvanterAdet(kulaklik));
            assertEquals(64, musteri.getBakiye());
            assertTrue(sistem.getGonderiler().isEmpty());
        }

        @Test
        void gorevliKabulKargoOlustururHerIkiTarafaBildirimGonderir() {
            GonderiTalebi talep = talep(OdemeTipi.GONDERICI);
            int gondericiOncesi = sistem.bildirimleriGetir(musteri).size();
            int aliciOncesi = sistem.bildirimleriGetir(alici).size();
            Kargo kargo = sistem.gonderiKabulEt(gorevli, talep.getNumara());

            assertEquals(GonderiDurumu.KABUL_EDILDI, talep.getDurum());
            assertEquals(kargo.getTakipNumarasi(), talep.getTakipNumarasi());
            assertEquals(KargoDurumu.KABUL_EDILDI, kargo.getDurum());
            assertEquals("Kulaklık x1", kargo.getIcerik());
            assertEquals(0.4, kargo.getAgirlikKg(), 1e-9);
            assertEquals(TestYardimcisi.ADRES, kargo.getAlici().getAdres());
            assertEquals(gondericiOncesi + 1, sistem.bildirimleriGetir(musteri).size());
            assertEquals(aliciOncesi + 1, sistem.bildirimleriGetir(alici).size());
            // teslim kodu yalniz aliciya gider
            assertThat(sonBildirim(alici).getMesaj()).contains("Teslimat kodu: " + kargo.getTeslimKodu());
            assertThat(sonBildirim(musteri).getMesaj()).doesNotContain("Teslimat kodu");
            assertThat(sonBildirim(musteri).getMesaj()).contains("Takip kodu: " + kargo.getTakipKodu());
        }

        @Test
        void aliciOnayiBekleyenGonderiGorevliTarafindanKabulEdilemez() {
            GonderiTalebi talep = talep(OdemeTipi.ALICI);
            assertEquals("Gönderi görevli onayında değil.",
                assertThrows(IllegalStateException.class, () -> sistem.gonderiKabulEt(gorevli, talep.getNumara())).getMessage());
            assertThrows(IllegalStateException.class, () -> sistem.gonderiReddet(gorevli, talep.getNumara()));
        }

        @Test
        void teslimEdilinceUrunAlicininEnvanterineGirer() {
            GonderiTalebi talep = talep(OdemeTipi.GONDERICI);
            Kargo kargo = sistem.gonderiKabulEt(gorevli, talep.getNumara());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
            assertEquals(0, alici.getEnvanterAdet(kulaklik));
            sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi(), kargo.getTeslimKodu());
            assertEquals(1, alici.getEnvanterAdet(kulaklik));
            assertEquals(GonderiDurumu.TESLIM_EDILDI, talep.getDurum());
            assertEquals(2, musteri.getEnvanterAdet(kulaklik));
        }

        @ParameterizedTest(name = "{0} oder: gorevli reddi ucreti odeyene iade eder")
        @EnumSource(OdemeTipi.class)
        void gorevliRedUcretiOdeyenKisiyeIadeEderUrunuGondericiyeGeriVerir(OdemeTipi tip) {
            GonderiTalebi talep = talep(tip);
            if (tip == OdemeTipi.ALICI) sistem.aliciOnayla(alici, talep.getNumara());
            sistem.gonderiReddet(gorevli, talep.getNumara());

            assertEquals(GonderiDurumu.REDDEDILDI, talep.getDurum());
            assertEquals(3, musteri.getEnvanterAdet(kulaklik));
            assertEquals(ILK_BAKIYE, musteri.getBakiye());
            assertEquals(2000, alici.getBakiye());
            assertEquals("G-201 görevli tarafından reddedildi. Ürün ve ücret iade edildi.", sonBildirim(musteri).getMesaj());
            assertEquals("G-201 görevli tarafından reddedildi.", sonBildirim(alici).getMesaj());
        }

        @Test
        void gonderiRedGorevliGerektirir() {
            GonderiTalebi talep = talep(OdemeTipi.GONDERICI);
            assertEquals("Görevli gerekli.",
                assertThrows(IllegalArgumentException.class, () -> sistem.gonderiReddet(null, talep.getNumara())).getMessage());
        }

        @Test
        void olmayanGonderiBulunamaz() {
            assertEquals("Gönderi talebi bulunamadı.",
                assertThrows(IllegalArgumentException.class, () -> sistem.gonderiKabulEt(gorevli, "G-999")).getMessage());
            assertThrows(IllegalArgumentException.class, () -> sistem.aliciOnayla(alici, null));
        }

        @Test
        void gonderiListesiTarafaOzeldir() {
            GonderiTalebi talep = talep(OdemeTipi.GONDERICI);
            Hesap ucuncu = yeniMusteri("ucuncu", "05551230011");
            assertEquals(List.of(talep), sistem.getGonderiler(musteri));
            assertEquals(List.of(talep), sistem.getGonderiler(alici));
            assertTrue(sistem.getGonderiler(ucuncu).isEmpty());
        }

        @Test
        void kendineGonderiYapilamaz() {
            assertEquals("Kendinize kargo gönderemezsiniz.",
                assertThrows(IllegalArgumentException.class, () -> sistem.gonderiTalebiOlustur(musteri, musteri, kulaklik, 1,
                    TestYardimcisi.ADRES, OdemeTipi.GONDERICI)).getMessage());
        }

        @ParameterizedTest(name = "alici rolu {0} olamaz")
        @EnumSource(value = HesapRolu.class, names = {"GOREVLI", "YONETICI"})
        void aliciMusteriOlmalidir(HesapRolu rol) {
            Hesap hedef = rol == HesapRolu.YONETICI ? yonetici : hesaplar.girisYap("faruk", "weghkraldır");
            assertThrows(IllegalArgumentException.class,
                () -> sistem.gonderiTalebiOlustur(musteri, hedef, kulaklik, 1, TestYardimcisi.ADRES, OdemeTipi.GONDERICI));
            assertThrows(IllegalArgumentException.class,
                () -> sistem.gonderiTalebiOlustur(hedef, alici, kulaklik, 1, TestYardimcisi.ADRES, OdemeTipi.GONDERICI));
        }

        @Test
        void odemeTipiZorunludur() {
            assertEquals("Ödeyecek kişiyi seçin.",
                assertThrows(IllegalArgumentException.class,
                    () -> sistem.gonderiTalebiOlustur(musteri, alici, kulaklik, 1, TestYardimcisi.ADRES, null)).getMessage());
        }

        @Test
        void adresEnAz20HarfOlmali() {
            assertEquals("Adres en az 20 harf içermeli.",
                assertThrows(IllegalArgumentException.class,
                    () -> sistem.gonderiTalebiOlustur(musteri, alici, kulaklik, 1, "abcdefghijklmnopqrs", OdemeTipi.GONDERICI)).getMessage());
            assertDoesNotThrow(() -> sistem.gonderiTalebiOlustur(musteri, alici, kulaklik, 1, "abcdefghijklmnopqrst", OdemeTipi.GONDERICI));
        }

        @ParameterizedTest(name = "adet {0} gecersiz")
        @ValueSource(ints = {0, -1})
        void adetEnAzBirOlmali(int adet) {
            assertEquals("Envanterden geçerli ürün ve adet seçin.",
                assertThrows(IllegalArgumentException.class,
                    () -> sistem.gonderiTalebiOlustur(musteri, alici, kulaklik, adet, TestYardimcisi.ADRES, OdemeTipi.GONDERICI)).getMessage());
        }

        @Test
        void katalogdaOlmayanVeNullUrunReddedilir() {
            Urun yabanci = new Urun(1, "Kulaklık", "", 799, 0.4);   // ayni alanlar, farkli nesne
            musteri.envantereEkle(yabanci, 1);
            assertThrows(IllegalArgumentException.class,
                () -> sistem.gonderiTalebiOlustur(musteri, alici, yabanci, 1, TestYardimcisi.ADRES, OdemeTipi.GONDERICI));
            assertThrows(IllegalArgumentException.class,
                () -> sistem.gonderiTalebiOlustur(musteri, alici, null, 1, TestYardimcisi.ADRES, OdemeTipi.GONDERICI));
        }

        @Test
        void envanterdekindenFazlaGonderilemezTamEsitlikGonderilir() {
            assertEquals("Envanterde yeterli ürün yok.",
                assertThrows(IllegalArgumentException.class,
                    () -> sistem.gonderiTalebiOlustur(musteri, alici, kulaklik, 4, TestYardimcisi.ADRES, OdemeTipi.GONDERICI)).getMessage());
            assertEquals(ILK_BAKIYE, musteri.getBakiye(), "reddedilen talep ucret almamali");
            sistem.gonderiTalebiOlustur(musteri, alici, kulaklik, 3, TestYardimcisi.ADRES, OdemeTipi.GONDERICI);
            assertEquals(0, musteri.getEnvanterAdet(kulaklik));
        }

        @Test
        void gonderiUcretiToplamAgirliktanHesaplanir() {
            musteri.envantereEkle(termos, 10);   // 6.0 kg -> ceil 6 -> 140 TL
            GonderiTalebi t = sistem.gonderiTalebiOlustur(musteri, alici, termos, 10, TestYardimcisi.ADRES, OdemeTipi.GONDERICI);
            assertEquals(50 + 6 * 15, t.getUcret());
        }
    }

    // ---------------------------------------------------------------- bildirimler

    @Nested
    @DisplayName("Bildirimler")
    class Bildirimler {
        @Test
        void bildirimlerTelefonaGoreFiltrelenir() {
            Hesap baska = yeniMusteri("baska", "05551230020");
            siparisVer();
            assertEquals(0, sistem.bildirimleriGetir(baska).size());
            assertThat(sistem.bildirimleriGetir(musteri)).isNotEmpty();
        }

        @Test
        void okunmamisSayisiOkumaylaAzalir() {
            int baslangic = sistem.okunmamisBildirimSayisi(musteri);
            siparisVer();
            assertEquals(baslangic + 1, sistem.okunmamisBildirimSayisi(musteri));
            sistem.bildirimiOku(musteri, sistem.bildirimleriGetir(musteri).size());
            assertEquals(baslangic, sistem.okunmamisBildirimSayisi(musteri));
        }

        @Test
        void bildirimiOkuTekBildirimiIsaretler() {
            siparisVer();
            sistem.bildirimiOku(musteri, 1);
            List<Bildirim> liste = sistem.bildirimleriGetir(musteri);
            assertTrue(liste.get(0).okunduMu());
            assertFalse(liste.get(liste.size() - 1).okunduMu());
        }

        @Test
        void tumBildirimleriOkuHepsiniIsaretler() {
            siparisVer();
            assertTrue(sistem.okunmamisBildirimSayisi(musteri) > 0);
            sistem.tumBildirimleriOku(musteri);
            assertEquals(0, sistem.okunmamisBildirimSayisi(musteri));
        }

        @Test
        void bildirimNumarasiSiniriGecerlidir() {
            int adet = sistem.bildirimleriGetir(musteri).size();
            assertDoesNotThrow(() -> sistem.bildirimiOku(musteri, 1));
            assertDoesNotThrow(() -> sistem.bildirimiOku(musteri, adet));
            assertEquals("Bildirim numarası geçersiz.",
                assertThrows(IllegalArgumentException.class, () -> sistem.bildirimiOku(musteri, 0)).getMessage());
            assertThrows(IllegalArgumentException.class, () -> sistem.bildirimiOku(musteri, adet + 1));
            assertThrows(IllegalArgumentException.class, () -> sistem.bildirimiOku(musteri, -1));
        }

        @Test
        void oturumsuzBildirimIslemleriReddedilir() {
            assertThrows(IllegalArgumentException.class, () -> sistem.bildirimleriGetir(null));
            assertThrows(IllegalArgumentException.class, () -> sistem.okunmamisBildirimSayisi(null));
            assertThrows(IllegalArgumentException.class, () -> sistem.bildirimiOku(null, 1));
            assertThrows(IllegalArgumentException.class, () -> sistem.tumBildirimleriOku(null));
        }

        @Test
        void bildirimListesiDegistirilemez() {
            assertThrows(UnsupportedOperationException.class, () -> sistem.bildirimleriGetir(musteri).clear());
        }

        @Test
        void kargoKaydiBildirimiBaglantiVeKoduIcerir() {
            Kargo kargo = sistem.kargoBul("TK-1002");
            Hesap mehmet = new Hesap("mehmet", "1234", "Mehmet Kaya", kargo.getAlici().getTelefon(), HesapRolu.MUSTERI);
            assertThat(sistem.bildirimleriGetir(mehmet)).extracting(Bildirim::getMesaj)
                .contains("TK-1002 oluşturuldu. Takip bağlantısı: takip/TK-1002. Doğrulama kodu: " + kargo.getTakipKodu());
        }
    }

    // ---------------------------------------------------------------- fis

    @Nested
    @DisplayName("Kargo fisi odeme bilgisi")
    class Fis {
        @Test
        void ornekKargoIcinOdemeBelirtilmemis() {
            Kargo kargo = sistem.kargoBul("TK-1001");
            String fis = sistem.fisMetni(musteri, "TK-1001", kargo.getTakipKodu());
            assertThat(fis).contains("Takip numarası : TK-1001").contains("Ödeme          : Görevli kaydı: belirtilmedi");
        }

        @Test
        void siparisKargosundaCuzdanSahibiYazar() {
            Kargo kargo = sistem.siparisKabulEt(gorevli, siparisVer().getNumara());
            String fis = sistem.fisMetni(musteri, kargo.getTakipNumarasi(), kargo.getTakipKodu());
            assertThat(fis).contains("Ödeme          : Taha Göktuğ Karaca (sipariş cüzdanı)");
        }

        @Test
        void gonderiKargosundaOdeyenTarafYazar() {
            Hesap alici = yeniMusteri("alan", "05551230006");
            musteri.envantereEkle(kulaklik, 1);
            GonderiTalebi talep = sistem.gonderiTalebiOlustur(musteri, alici, kulaklik, 1, TestYardimcisi.ADRES, OdemeTipi.ALICI);
            sistem.aliciOnayla(alici, talep.getNumara());
            Kargo kargo = sistem.gonderiKabulEt(gorevli, talep.getNumara());
            String fis = sistem.fisMetni(alici, kargo.getTakipNumarasi(), kargo.getTakipKodu());
            assertThat(fis).contains("Ödeme          : Test Kullanıcı (Alıcı öder)");
        }

        @Test
        void iadeKargosundaMagazaOdemeYapmisSayilir() {
            Siparis siparis = siparisVer();
            teslimEdilmisSiparisKargosu(siparis);
            IadeTalebi iade = sistem.iadeTalebiOlustur(musteri, siparis.getNumara(), "Ürün hasarlı");
            Kargo kargo = sistem.iadeKabulEt(gorevli, iade.getNumara());
            assertThat(sistem.fisMetni(musteri, kargo.getTakipNumarasi(), kargo.getTakipKodu()))
                .contains("Ödeme          : TK Mağaza (iade kargosu)");
        }

        @Test
        void fisIcinTakipKoduDogrulanir() {
            assertThrows(IllegalArgumentException.class, () -> sistem.fisMetni(musteri, "TK-1001", "yanlis"));
        }
    }
}
