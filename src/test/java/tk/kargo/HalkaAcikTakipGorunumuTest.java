package tk.kargo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("HalkaAcikTakipGorunumu: giriş yapmadan gorulen takip ekrani kisisel bilgi sizdirmaz")
class HalkaAcikTakipGorunumuTest {
    private HalkaAcikTakipGorunumu gorunum;
    private Kargo kargo;

    @BeforeEach
    void hazirla() {
        gorunum = new HalkaAcikTakipGorunumu();
        kargo = TestYardimcisi.kargo();
    }

    private String ciktiAl() {
        PrintStream eski = System.out;
        ByteArrayOutputStream tampon = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(tampon, true, StandardCharsets.UTF_8));
            gorunum.goster(kargo, TestYardimcisi.rota());
            return tampon.toString(StandardCharsets.UTF_8);
        } finally {
            System.setOut(eski);
        }
    }

    @Test
    void adTelefonVeAdresMaskelenir() {
        String cikti = ciktiAl();
        assertThat(cikti)
            .contains("Gönderici      Al* Ve**")
            .contains("Alıcı          Ay** Yı****")
            .contains("Telefon        05*********")
            .contains("Adres          Ma***** ****** ******* ******* / Malatya")
            .doesNotContain("Ali Veli").doesNotContain("Ayşe Yılmaz")
            .doesNotContain(TestYardimcisi.ALICI_TEL).doesNotContain("Atatürk");
    }

    @ParameterizedTest(name = "{0} adim -> %{1}")
    @CsvSource({"0, 0", "1, 25", "2, 50", "3, 75", "4, 100"})
    void ilerlemeYuzdesiKonumSirasinaGoreHesaplanir(int adim, int yuzde) {
        TestYardimcisi.ilerlet(kargo, adim);
        assertThat(ciktiAl()).contains("%" + yuzde + System.lineSeparator());
    }

    @Test
    void kargoNeredeBolumuMevcutKonumuIsaretler() {
        TestYardimcisi.ilerlet(kargo, 2);
        String cikti = ciktiAl();
        assertThat(cikti).contains("KARGO NEREDE?")
            .contains("◆  Malatya aktarma  ← KARGO BURADA")
            .contains("●  TK Mağaza")
            .contains("○  Teslimat noktası");
    }

    @Test
    void hareketAciklamalariGuvenliMetneCevrilir() {
        TestYardimcisi.ilerlet(kargo, 3);
        kargo.teslimEdilemedi("Kapıdaki komşu Mehmet Bey evde yok", "x");
        kargo.yenidenDagitimaCikar("x");
        kargo.ilerlet(TestYardimcisi.rota(), kargo.getTeslimKodu(), "Komşu Mehmet");
        String cikti = ciktiAl();
        assertThat(cikti)
            .doesNotContain("Mehmet").doesNotContain("komşu")
            .contains("Teslim edilemedi.").contains("Teslim tamamlandı.")
            .contains("Yeniden dağıtıma çıkarıldı.");
    }

    @Test
    void teslimOzetiTeslimAlaniMaskeleyerekGosterir() {
        TestYardimcisi.ilerlet(kargo, 4);
        assertThat(ciktiAl()).contains("TESLİMAT ÖZETİ").contains("Teslim alan    Ay** Yı****")
            .contains("Deneme sayısı  1");
    }

    @Test
    void teslimOzetiTeslimEdilmedenGosterilmez() {
        assertThat(ciktiAl()).doesNotContain("TESLİMAT ÖZETİ");
    }

    @Test
    void subeBeklemeSuresiSubedeYazilir() {
        kargo.teslimatTercihiDegistir(TeslimatTercihi.SUBEDEN, "x");
        TestYardimcisi.ilerlet(kargo, 3);
        assertThat(ciktiAl()).contains("Şube süresi    3 gün kaldı").contains("Şubeden alacağım");
    }

    @Test
    void adreseTeslimdeSubeSatiriYoktur() {
        assertThat(ciktiAl()).doesNotContain("Şube süresi");
    }
}
