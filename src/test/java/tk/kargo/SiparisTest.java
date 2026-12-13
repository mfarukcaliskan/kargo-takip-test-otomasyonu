package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("Siparis: BEKLIYOR -> KABUL_EDILDI | REDDEDILDI durum makinesi")
class SiparisTest {
    private Hesap hesap;
    private Alici alici;
    private Urun kulaklik;
    private Urun termos;
    private List<SepetKalemi> kalemler;

    @BeforeEach
    void hazirla() {
        hesap = new Hesap("test", "1234", "Test Kişi", "05551112233", HesapRolu.MUSTERI);
        alici = new Alici("Test Kişi", "05551112233", TestYardimcisi.ADRES);
        kulaklik = new Urun(1, "Kulaklık", "", 799, 0.4);
        termos = new Urun(3, "Termos", "", 399, 0.6);
        kalemler = List.of(new SepetKalemi(kulaklik, 2), new SepetKalemi(termos, 1));
    }

    private Siparis yeni() {
        return new Siparis("S-1", hesap, kalemler, alici, 80);
    }

    @Test
    void yeniSiparisOnayBekler() {
        Siparis siparis = yeni();
        assertEquals(SiparisDurumu.BEKLIYOR, siparis.getDurum());
        assertNull(siparis.getTakipNumarasi());
        assertEquals("S-1", siparis.getNumara());
        assertSame(hesap, siparis.getHesap());
        assertSame(alici, siparis.getAlici());
    }

    @Test
    void tutarlarVeAgirlikKalemlerdenHesaplanir() {
        Siparis siparis = yeni();
        assertEquals(799 * 2 + 399, siparis.getUrunTutari());
        assertEquals(80, siparis.getKargoUcreti());
        assertEquals(1997 + 80, siparis.getGenelToplam());
        assertEquals(0.8 + 0.6, siparis.getAgirlikKg(), 1e-9);
    }

    @Test
    void ozetKalemleriVirgulleBirlestirir() {
        assertEquals("Kulaklık x2, Termos x1", yeni().getOzet());
        assertEquals("Kulaklık x2", new Siparis("S-2", hesap, List.of(kalemler.get(0)), alici, 65).getOzet());
    }

    @Test
    void bosVeNullKalemListesiReddedilir() {
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
            () -> new Siparis("S-1", hesap, List.of(), alici, 65));
        assertEquals("Sipariş boş olamaz.", hata.getMessage());
        assertThrows(IllegalArgumentException.class, () -> new Siparis("S-1", hesap, null, alici, 65));
    }

    @Test
    void kalemListesiDisaridanDegistirilemezVeKopyalanir() {
        List<SepetKalemi> degisebilir = new ArrayList<>(kalemler);
        Siparis siparis = new Siparis("S-1", hesap, degisebilir, alici, 80);
        degisebilir.clear();
        assertEquals(2, siparis.getKalemler().size());
        assertThrows(UnsupportedOperationException.class, () -> siparis.getKalemler().clear());
    }

    @Test
    void kabulEtmeTakipNumarasiniKaydeder() {
        Siparis siparis = yeni();
        siparis.kabulEt("TK-1005");
        assertEquals(SiparisDurumu.KABUL_EDILDI, siparis.getDurum());
        assertEquals("TK-1005", siparis.getTakipNumarasi());
    }

    @Test
    void reddetmeTakipNumarasiVermez() {
        Siparis siparis = yeni();
        siparis.reddet();
        assertEquals(SiparisDurumu.REDDEDILDI, siparis.getDurum());
        assertNull(siparis.getTakipNumarasi());
    }

    @ParameterizedTest(name = "{0} durumundaki siparis tekrar islenemez")
    @EnumSource(value = SiparisDurumu.class, names = {"KABUL_EDILDI", "REDDEDILDI"})
    void islenmisSiparisTekrarKabulVeyaRedEdilemez(SiparisDurumu durum) {
        Siparis siparis = yeni();
        if (durum == SiparisDurumu.KABUL_EDILDI) siparis.kabulEt("TK-1");
        else siparis.reddet();
        IllegalStateException kabul = assertThrows(IllegalStateException.class, () -> siparis.kabulEt("TK-2"));
        IllegalStateException red = assertThrows(IllegalStateException.class, siparis::reddet);
        assertEquals("Bu sipariş zaten işlem görmüş.", kabul.getMessage());
        assertEquals("Bu sipariş zaten işlem görmüş.", red.getMessage());
        assertEquals(durum, siparis.getDurum());
    }

    @Test
    void reddedilenSiparisinTakipNumarasiSonradanAtanamaz() {
        Siparis siparis = yeni();
        siparis.reddet();
        assertThrows(IllegalStateException.class, () -> siparis.kabulEt("TK-9"));
        assertNull(siparis.getTakipNumarasi());
    }

    @ParameterizedTest(name = "{0} -> {1} / {2}")
    @CsvSource({"BEKLIYOR, kabul, true", "BEKLIYOR, red, true",
        "KABUL_EDILDI, kabul, false", "KABUL_EDILDI, red, false",
        "REDDEDILDI, kabul, false", "REDDEDILDI, red, false"})
    @DisplayName("Karar tablosu: baslangic durumu x gorevli karari")
    void kararTablosu(SiparisDurumu baslangic, String karar, boolean izinli) {
        Siparis siparis = yeni();
        if (baslangic == SiparisDurumu.KABUL_EDILDI) siparis.kabulEt("TK-1");
        if (baslangic == SiparisDurumu.REDDEDILDI) siparis.reddet();
        Runnable islem = karar.equals("kabul") ? () -> siparis.kabulEt("TK-7") : siparis::reddet;
        if (izinli) assertDoesNotThrow(islem::run);
        else assertThrows(IllegalStateException.class, islem::run);
    }
}
