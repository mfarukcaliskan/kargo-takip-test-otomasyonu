package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("GonderiTalebi: odeme tipine gore baslangic durumu ve durum makinesi")
class GonderiTalebiTest {
    private Hesap gonderici;
    private Hesap alici;
    private Urun urun;

    @BeforeEach
    void hazirla() {
        gonderici = new Hesap("g", "1234", "Gönderen Kişi", "05551112233", HesapRolu.MUSTERI);
        alici = new Hesap("a", "1234", "Alan Kişi", "05554445566", HesapRolu.MUSTERI);
        urun = new Urun(1, "Kulaklık", "", 799, 0.4);
    }

    private GonderiTalebi yeni(OdemeTipi tip) {
        return new GonderiTalebi("G-1", gonderici, alici, TestYardimcisi.ADRES, urun, 2, tip, 65);
    }

    private GonderiTalebi durumda(OdemeTipi tip, GonderiDurumu durum) {
        GonderiTalebi talep = yeni(tip);
        switch (durum) {
            case ALICI_ONAYI -> { }
            case GOREVLI_ONAYI -> { if (tip == OdemeTipi.ALICI) talep.aliciOnayla(); }
            case KABUL_EDILDI -> { if (tip == OdemeTipi.ALICI) talep.aliciOnayla(); talep.kabulEt("TK-1"); }
            case REDDEDILDI -> talep.reddet();
            case TESLIM_EDILDI -> { if (tip == OdemeTipi.ALICI) talep.aliciOnayla(); talep.kabulEt("TK-1"); talep.teslimEt(); }
        }
        return talep;
    }

    @ParameterizedTest(name = "{0} oder -> baslangic {1}")
    @CsvSource({"GONDERICI, GOREVLI_ONAYI", "ALICI, ALICI_ONAYI"})
    @DisplayName("Karar tablosu: odeme tipi x baslangic durumu")
    void baslangicDurumuOdemeTipineBaglidir(OdemeTipi tip, GonderiDurumu beklenen) {
        assertEquals(beklenen, yeni(tip).getDurum());
    }

    @Test
    void alanlarAynenDoner() {
        GonderiTalebi talep = yeni(OdemeTipi.GONDERICI);
        assertEquals("G-1", talep.getNumara());
        assertSame(gonderici, talep.getGonderici());
        assertSame(alici, talep.getAlici());
        assertEquals(TestYardimcisi.ADRES, talep.getAdres());
        assertSame(urun, talep.getUrun());
        assertEquals(2, talep.getAdet());
        assertEquals(OdemeTipi.GONDERICI, talep.getOdemeTipi());
        assertEquals(65, talep.getUcret());
        assertNull(talep.getTakipNumarasi());
    }

    @Test
    void aliciOnayiSonrasiGorevliOnayinaGecer() {
        GonderiTalebi talep = yeni(OdemeTipi.ALICI);
        talep.aliciOnayla();
        assertEquals(GonderiDurumu.GOREVLI_ONAYI, talep.getDurum());
    }

    @Test
    void tamAkisKabulVeTeslim() {
        GonderiTalebi talep = durumda(OdemeTipi.GONDERICI, GonderiDurumu.GOREVLI_ONAYI);
        talep.kabulEt("TK-1020");
        assertEquals(GonderiDurumu.KABUL_EDILDI, talep.getDurum());
        assertEquals("TK-1020", talep.getTakipNumarasi());
        talep.teslimEt();
        assertEquals(GonderiDurumu.TESLIM_EDILDI, talep.getDurum());
    }

    @ParameterizedTest(name = "{0} oder, {1} durumunda {2} -> izinli={3}")
    @CsvSource({
        "ALICI, ALICI_ONAYI, aliciOnayla, true",
        "ALICI, ALICI_ONAYI, kabul, false",
        "ALICI, ALICI_ONAYI, reddet, true",
        "ALICI, ALICI_ONAYI, teslim, false",
        "GONDERICI, GOREVLI_ONAYI, aliciOnayla, false",
        "GONDERICI, GOREVLI_ONAYI, kabul, true",
        "GONDERICI, GOREVLI_ONAYI, reddet, true",
        "GONDERICI, GOREVLI_ONAYI, teslim, false",
        "GONDERICI, KABUL_EDILDI, aliciOnayla, false",
        "GONDERICI, KABUL_EDILDI, kabul, false",
        "GONDERICI, KABUL_EDILDI, reddet, false",
        "GONDERICI, KABUL_EDILDI, teslim, true",
        "GONDERICI, REDDEDILDI, aliciOnayla, false",
        "GONDERICI, REDDEDILDI, kabul, false",
        "GONDERICI, REDDEDILDI, reddet, false",
        "GONDERICI, REDDEDILDI, teslim, false",
        "GONDERICI, TESLIM_EDILDI, kabul, false",
        "GONDERICI, TESLIM_EDILDI, reddet, false",
        "GONDERICI, TESLIM_EDILDI, teslim, false"})
    @DisplayName("Durum gecis matrisi")
    void gecisMatrisi(OdemeTipi tip, GonderiDurumu baslangic, String eylem, boolean izinli) {
        GonderiTalebi talep = durumda(tip, baslangic);
        assertEquals(baslangic, talep.getDurum(), "on kosul");
        Runnable islem = switch (eylem) {
            case "aliciOnayla" -> talep::aliciOnayla;
            case "kabul" -> () -> talep.kabulEt("TK-3");
            case "reddet" -> talep::reddet;
            default -> talep::teslimEt;
        };
        if (izinli) {
            assertDoesNotThrow(islem::run);
        } else {
            assertThrows(IllegalStateException.class, islem::run);
            assertEquals(baslangic, talep.getDurum());
        }
    }

    @ParameterizedTest
    @EnumSource(OdemeTipi.class)
    void gorevliOnayindaKabulTakipNumarasiniAtar(OdemeTipi tip) {
        GonderiTalebi talep = durumda(tip, GonderiDurumu.GOREVLI_ONAYI);
        talep.kabulEt("TK-77");
        assertEquals("TK-77", talep.getTakipNumarasi());
    }

    @Test
    void reddedilmisGonderiTakipNumarasiAlamaz() {
        GonderiTalebi talep = durumda(OdemeTipi.GONDERICI, GonderiDurumu.REDDEDILDI);
        assertNull(talep.getTakipNumarasi());
        assertThrows(IllegalStateException.class, () -> talep.kabulEt("TK-1"));
        assertNull(talep.getTakipNumarasi());
    }

    @Test
    void hataMesajlari() {
        GonderiTalebi talep = durumda(OdemeTipi.GONDERICI, GonderiDurumu.GOREVLI_ONAYI);
        assertEquals("Alıcı onayı bekleyen gönderi yok.",
            assertThrows(IllegalStateException.class, talep::aliciOnayla).getMessage());
        assertEquals("Gönderi kabul edilmedi.",
            assertThrows(IllegalStateException.class, talep::teslimEt).getMessage());
        talep.kabulEt("TK-1");
        assertEquals("Gönderi görevli onayında değil.",
            assertThrows(IllegalStateException.class, () -> talep.kabulEt("TK-2")).getMessage());
        assertEquals("Bu gönderi artık reddedilemez.",
            assertThrows(IllegalStateException.class, talep::reddet).getMessage());
    }
}
