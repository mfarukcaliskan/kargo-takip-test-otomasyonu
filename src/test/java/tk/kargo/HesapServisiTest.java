package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("HesapServisi: giris, kullanici olusturma, rol kontrolleri")
class HesapServisiTest {
    private HesapServisi servis;
    private Hesap yonetici;

    @BeforeEach
    void hazirla() {
        servis = new HesapServisi();
        yonetici = servis.girisYap("admin", "admin123");
    }

    private Hesap olustur(String kullanici, String parola, String ad, String telefon, HesapRolu rol) {
        return servis.kullaniciOlustur(yonetici, kullanici, parola, ad, telefon, rol);
    }

    private IllegalArgumentException olusturmaHatasi(String kullanici, String parola, String ad, String telefon, HesapRolu rol) {
        return assertThrows(IllegalArgumentException.class, () -> olustur(kullanici, parola, ad, telefon, rol));
    }

    @Nested
    @DisplayName("Giris")
    class Giris {
        @ParameterizedTest(name = "{0} / {1} -> {2}")
        @CsvSource({"admin, admin123, YONETICI", "faruk, weghkraldır, GOREVLI", "taha, fenerbahçe1907, MUSTERI"})
        void varsayilanHesaplarGirisYapar(String kullanici, String parola, HesapRolu rol) {
            Hesap hesap = servis.girisYap(kullanici, parola);
            assertEquals(rol, hesap.getRol());
            assertEquals(kullanici, hesap.getKullaniciAdi());
        }

        @Test
        void kullaniciAdiBuyukKucukHarfDuyarsizVeKirpilir() {
            Locale eski = Locale.getDefault();
            try {
                Locale.setDefault(Locale.ENGLISH);   // makine yerel ayarindan bagimsiz (bkz. YerelAyarTest)
                assertSame(servis.girisYap("admin", "admin123"), servis.girisYap("  ADMIN ", "admin123"));
            } finally {
                Locale.setDefault(eski);
            }
        }

        @Test
        void parolaBuyukKucukHarfDuyarlidir() {
            assertThrows(IllegalArgumentException.class, () -> servis.girisYap("admin", "ADMIN123"));
        }

        @ParameterizedTest(name = "kullanici=\"{0}\" parola=\"{1}\"")
        @CsvSource(nullValues = "NULL", value = {
            "admin, yanlis", "admin, ''", "admin, NULL", "NULL, admin123", "yok, admin123", "'', admin123",
            "admin, ' admin123'", "admin, 'admin123 '"})
        void hataliGirisAyniMesajiVerir(String kullanici, String parola) {
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> servis.girisYap(kullanici, parola));
            assertEquals("Kullanıcı adı veya parola hatalı.", hata.getMessage());
        }

        @Test
        void ayniHesapNesnesiDonerOturumlarPaylasilir() {
            assertSame(servis.girisYap("taha", "fenerbahçe1907"), servis.girisYap("taha", "fenerbahçe1907"));
        }

        @Test
        void varsayilanMusteriBaslangicBakiyesineSahiptir() {
            assertEquals(2500, servis.girisYap("taha", "fenerbahçe1907").getBakiye());
            assertEquals(0, yonetici.getBakiye());
        }
    }

    @Nested
    @DisplayName("Kullanici olusturma dogrulamalari")
    class Olusturma {
        @Test
        void gecerliMusteriOlusturulurVeBaslangicBakiyesiAlir() {
            Hesap hesap = olustur("yeni_musteri", "1234", "Yeni Müşteri", "05551234567", HesapRolu.MUSTERI);
            assertEquals("yeni_musteri", hesap.getKullaniciAdi());
            assertEquals("Yeni Müşteri", hesap.getAd());
            assertEquals(HesapRolu.MUSTERI, hesap.getRol());
            assertEquals(2000, hesap.getBakiye());
            assertEquals(1, hesap.getParaHareketleri().size());
            assertSame(hesap, servis.girisYap("yeni_musteri", "1234"));
        }

        @Test
        void gorevliBakiyesizOlusturulur() {
            Hesap hesap = olustur("gorevli1", "abcd", "Görevli Kişi", "05551234567", HesapRolu.GOREVLI);
            assertEquals(0, hesap.getBakiye());
            assertEquals(HesapRolu.GOREVLI, hesap.getRol());
        }

        @Test
        void kullaniciAdiKucukHarfeCevrilirAdTelefonKirpilir() {
            Hesap hesap = olustur("  AbC_9 ", "1234", "  Ali Veli  ", " 05551234567 ", HesapRolu.MUSTERI);
            assertEquals("abc_9", hesap.getKullaniciAdi());
            assertEquals("Ali Veli", hesap.getAd());
            assertEquals("05551234567", hesap.getTelefon());
        }

        @ParameterizedTest(name = "kullanici adi \"{0}\" gecerli")
        @ValueSource(strings = {"abc", "a_1", "___", "123", "abcdefghijklmnopqrst"})
        void kullaniciAdiUzunlukSiniriIcinde(String ad) {
            assertDoesNotThrow(() -> olustur(ad, "1234", "Ali Veli", "05551234567", HesapRolu.MUSTERI));
        }

        @ParameterizedTest(name = "kullanici adi \"{0}\" gecersiz")
        @NullAndEmptySource
        @ValueSource(strings = {"a", "ab", "abcdefghijklmnopqrstu", "ab-c", "ab c", "ünal", "ab.c", "ab@c", "ğüş"})
        void gecersizKullaniciAdiReddedilir(String ad) {
            IllegalArgumentException hata = olusturmaHatasi(ad, "1234", "Ali Veli", "05551234567", HesapRolu.MUSTERI);
            assertEquals("Kullanıcı adı 3-20 karakter olmalı; küçük harf, rakam ve _ kullanılabilir.", hata.getMessage());
        }

        @Test
        void ayniKullaniciAdiIkinciKezKullanilamaz() {
            IllegalArgumentException hata = olusturmaHatasi("TAHA", "1234", "Ali Veli", "05551234567", HesapRolu.MUSTERI);
            assertEquals("Bu kullanıcı adı zaten kullanılıyor.", hata.getMessage());
        }

        @ParameterizedTest(name = "parola \"{0}\" gecerli")
        @ValueSource(strings = {"1234", "abcd", "    ", "çok uzun bir parola olabilir"})
        void enAzDortKarakterliParolaKabulEdilir(String parola) {
            assertDoesNotThrow(() -> olustur("kullanici1", parola, "Ali Veli", "05551234567", HesapRolu.MUSTERI));
        }

        @ParameterizedTest(name = "parola \"{0}\" gecersiz")
        @NullAndEmptySource
        @ValueSource(strings = {"1", "12", "123"})
        void dortKarakterdenKisaParolaReddedilir(String parola) {
            IllegalArgumentException hata = olusturmaHatasi("kullanici1", parola, "Ali Veli", "05551234567", HesapRolu.MUSTERI);
            assertEquals("Parola en az 4 karakter olmalı.", hata.getMessage());
        }

        @ParameterizedTest(name = "ad \"{0}\" gecerli")
        @ValueSource(strings = {"Al", "Ali Veli", "A l", "1A2l3", "Çağrı"})
        void enAzIkiHarfliAdKabulEdilir(String ad) {
            assertDoesNotThrow(() -> olustur("kullanici1", "1234", ad, "05551234567", HesapRolu.MUSTERI));
        }

        @ParameterizedTest(name = "ad \"{0}\" gecersiz")
        @NullAndEmptySource
        @ValueSource(strings = {" ", "A", " A ", "12", "A1", "--", "1 2 3"})
        void ikidenAzHarfIcerenAdReddedilir(String ad) {
            IllegalArgumentException hata = olusturmaHatasi("kullanici1", "1234", ad, "05551234567", HesapRolu.MUSTERI);
            assertEquals("Ad soyad en az 2 harf içermeli.", hata.getMessage());
        }

        @ParameterizedTest(name = "telefon \"{0}\" gecerli")
        @ValueSource(strings = {"05000000010", "05999999999", "05551234567"})
        void gecerliTelefon(String telefon) {
            assertDoesNotThrow(() -> olustur("kullanici1", "1234", "Ali Veli", telefon, HesapRolu.MUSTERI));
        }

        @ParameterizedTest(name = "telefon \"{0}\" gecersiz")
        @NullAndEmptySource
        @ValueSource(strings = {"0555123456", "055512345678", "15551234567", "04551234567", "5551234567",
            "0555123456a", "05 551234567", "+905551234567", "05551234 67", "0500000000"})
        void gecersizTelefonReddedilir(String telefon) {
            IllegalArgumentException hata = olusturmaHatasi("kullanici1", "1234", "Ali Veli", telefon, HesapRolu.MUSTERI);
            assertEquals("Telefon 05 ile başlayan 11 haneli cep numarası olmalı.", hata.getMessage());
        }

        @Test
        void telefonBaskaHesaptaKayitliysaReddedilir() {
            IllegalArgumentException hata = olusturmaHatasi("kullanici1", "1234", "Ali Veli", "05000000001", HesapRolu.MUSTERI);
            assertEquals("Bu telefon başka bir hesapta kayıtlı.", hata.getMessage());
        }

        @Test
        void ayniTelefonIkinciYeniHesaptaDaReddedilir() {
            olustur("kullanici1", "1234", "Ali Veli", "05551234567", HesapRolu.MUSTERI);
            assertThrows(IllegalArgumentException.class,
                () -> olustur("kullanici2", "1234", "Ali Veli", "05551234567", HesapRolu.GOREVLI));
        }

        @ParameterizedTest(name = "rol {0} olusturulabilir mi: {1}")
        @CsvSource({"MUSTERI, true", "GOREVLI, true", "YONETICI, false"})
        void sadeceMusteriVeGorevliOlusturulabilir(HesapRolu rol, boolean izinli) {
            if (izinli) {
                assertDoesNotThrow(() -> olustur("kullanici1", "1234", "Ali Veli", "05551234567", rol));
            } else {
                IllegalArgumentException hata = olusturmaHatasi("kullanici1", "1234", "Ali Veli", "05551234567", rol);
                assertEquals("Müşteri veya görevli rolü seçin.", hata.getMessage());
            }
        }

        @Test
        void nullRolReddedilir() {
            assertEquals("Müşteri veya görevli rolü seçin.",
                olusturmaHatasi("kullanici1", "1234", "Ali Veli", "05551234567", null).getMessage());
        }

        @Test
        void basarisizOlusturmaHesapEklemez() {
            olusturmaHatasi("kullanici1", "12", "Ali Veli", "05551234567", HesapRolu.MUSTERI);
            assertEquals(3, servis.hesaplariGetir(yonetici).size());
            assertThrows(IllegalArgumentException.class, () -> servis.girisYap("kullanici1", "12"));
        }
    }

    @Nested
    @DisplayName("Rol kontrolleri (karar tablosu)")
    class RolKontrolleri {
        @ParameterizedTest(name = "{0} rolu yonetici islemi yapamaz={1}")
        @CsvSource({"MUSTERI, true", "GOREVLI, true", "YONETICI, false"})
        void sadeceYoneticiHesapOlusturabilir(HesapRolu rol, boolean reddedilmeli) {
            Hesap hesap = girisYapRol(rol);
            Runnable islem = () -> servis.kullaniciOlustur(hesap, "kullanici1", "1234", "Ali Veli", "05551234567", HesapRolu.MUSTERI);
            if (reddedilmeli) {
                IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, islem::run);
                assertEquals("Bu işlem için yönetici girişi gerekli.", hata.getMessage());
            } else {
                assertDoesNotThrow(islem::run);
            }
        }

        @ParameterizedTest
        @EnumSource(value = HesapRolu.class, names = {"MUSTERI", "GOREVLI"})
        void yoneticiOlmayanBakiyeYukleyemezVeHesaplariListeleyemez(HesapRolu rol) {
            Hesap hesap = girisYapRol(rol);
            assertThrows(IllegalArgumentException.class, () -> servis.bakiyeYukle(hesap, "taha", 100));
            assertThrows(IllegalArgumentException.class, () -> servis.hesaplariGetir(hesap));
        }

        @Test
        void nullYoneticiReddedilir() {
            assertThrows(IllegalArgumentException.class, () -> servis.hesaplariGetir(null));
            assertThrows(IllegalArgumentException.class, () -> servis.bakiyeYukle(null, "taha", 100));
            assertThrows(IllegalArgumentException.class,
                () -> servis.kullaniciOlustur(null, "abc", "1234", "Ali Veli", "05551234567", HesapRolu.MUSTERI));
        }

        @Test
        void servisinKayitliOlmayanSahteYoneticiReddedilir() {
            Hesap sahte = new Hesap("admin", "x", "Sahte Yönetici", "05999999999", HesapRolu.YONETICI);
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> servis.hesaplariGetir(sahte));
            assertEquals("Bu işlem için yönetici girişi gerekli.", hata.getMessage());
        }

        private Hesap girisYapRol(HesapRolu rol) {
            return switch (rol) {
                case YONETICI -> yonetici;
                case GOREVLI -> servis.girisYap("faruk", "weghkraldır");
                case MUSTERI -> servis.girisYap("taha", "fenerbahçe1907");
            };
        }
    }

    @Nested
    @DisplayName("Bakiye yukleme ve hesap listesi")
    class Bakiye {
        @Test
        void yoneticiMusteriyeBakiyeYukler() {
            Hesap taha = servis.girisYap("taha", "fenerbahçe1907");
            servis.bakiyeYukle(yonetici, "taha", 100);
            assertEquals(2600, taha.getBakiye());
            assertEquals(100, taha.getParaHareketleri().get(1).getTutar());
        }

        @Test
        void kullaniciAdiKirpilipKucultulur() {
            servis.bakiyeYukle(yonetici, " TAHA ", 1);
            assertEquals(2501, servis.girisYap("taha", "fenerbahçe1907").getBakiye());
        }

        @ParameterizedTest(name = "kullanici {0} musteri degil")
        @ValueSource(strings = {"admin", "faruk", "yok"})
        void musteriOlmayanHesabaYuklenemez(String kullanici) {
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> servis.bakiyeYukle(yonetici, kullanici, 100));
            assertEquals("Alıcı müşteri hesabı bulunamadı.", hata.getMessage());
        }

        @Test
        void nullKullaniciAdiReddedilir() {
            assertThrows(IllegalArgumentException.class, () -> servis.bakiyeYukle(yonetici, null, 100));
        }

        @ParameterizedTest(name = "tutar {0} gecersiz")
        @ValueSource(ints = {0, -1})
        void sifirVeNegatifTutarReddedilir(int tutar) {
            assertThrows(IllegalArgumentException.class, () -> servis.bakiyeYukle(yonetici, "taha", tutar));
            assertEquals(2500, servis.girisYap("taha", "fenerbahçe1907").getBakiye());
        }

        @Test
        void hesapListesiUcVarsayilanHesabiIcerirVeDegistirilemez() {
            List<Hesap> hesaplar = servis.hesaplariGetir(yonetici);
            assertEquals(3, hesaplar.size());
            assertThrows(UnsupportedOperationException.class, () -> hesaplar.add(yonetici));
            assertThrows(UnsupportedOperationException.class, hesaplar::clear);
        }

        @Test
        void musteriBulMusteriDonerDigerRolleriReddeder() {
            assertEquals("taha", servis.musteriBul("taha").getKullaniciAdi());
            assertThrows(IllegalArgumentException.class, () -> servis.musteriBul("faruk"));
        }
    }
}
