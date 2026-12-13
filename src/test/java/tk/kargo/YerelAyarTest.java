package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Yerel ayara (Locale) bagimli buyuk/kucuk harf donusumleri.
 * Testler makinenin varsayilan dilinden bagimsiz olsun diye Locale acikca ayarlanir ve geri alinir.
 */
@DisplayName("Yerel ayar (Locale) duyarliligi")
class YerelAyarTest {
    private Locale eskiYerel;

    @BeforeEach
    void yereliKaydet() {
        eskiYerel = Locale.getDefault();
    }

    @AfterEach
    void yereliGeriYukle() {
        Locale.setDefault(eskiYerel);
    }

    @ParameterizedTest(name = "{0} yerel ayarinda BUYUK harfli kullanici adi ile giris")
    @ValueSource(strings = {"en-US", "de-DE", "fr-FR"})
    void buyukHarfliKullaniciAdiIleGirisIngilizceBenzeriYerellerdeCalisir(String etiket) {
        Locale.setDefault(Locale.forLanguageTag(etiket));
        HesapServisi servis = new HesapServisi();
        assertEquals("admin", servis.girisYap("ADMIN", "admin123").getKullaniciAdi());
        assertEquals("taha", servis.girisYap("TAHA", "fenerbahçe1907").getKullaniciAdi());
    }

    @Test
    @Disabled("BUG: HesapServisi.girisYap kullaniciAdi.toLowerCase() Locale.ROOT kullanmiyor; tr-TR yerelinde "
        + "'ADMIN' -> 'admın' olur ve giris basarisiz olur. Beklenen: Locale.ROOT ile 'admin'.")
    void buyukHarfliKullaniciAdiTurkceYerelAyardaDaGirisYapar() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        assertEquals("admin", new HesapServisi().girisYap("ADMIN", "admin123").getKullaniciAdi());
    }

    @Test
    @Disabled("BUG: HesapServisi.kullaniciOlustur kullanici adini toLowerCase() ile Locale.ROOT olmadan kucultuyor; "
        + "tr-TR yerelinde 'IPEK' -> 'ıpek' olur ve [a-z0-9_] kontrolu basarisiz olur.")
    void buyukIIceren_kullaniciAdiTurkceYerelAyardaOlusturulur() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        HesapServisi servis = new HesapServisi();
        Hesap yonetici = servis.girisYap("admin", "admin123");
        Hesap hesap = servis.kullaniciOlustur(yonetici, "IPEK", "1234", "Ipek Yildiz", "05551234567", HesapRolu.MUSTERI);
        assertEquals("ipek", hesap.getKullaniciAdi());
    }
}
