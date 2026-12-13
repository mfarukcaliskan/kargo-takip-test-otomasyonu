package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("IadeTalebi: BEKLIYOR -> KARGODA -> TAMAMLANDI | REDDEDILDI")
class IadeTalebiTest {
    private Siparis siparis;

    @BeforeEach
    void hazirla() {
        Hesap hesap = new Hesap("test", "1234", "Test Kişi", "05551112233", HesapRolu.MUSTERI);
        Urun urun = new Urun(1, "Kulaklık", "", 799, 0.4);
        siparis = new Siparis("S-1", hesap, List.of(new SepetKalemi(urun, 1)),
            new Alici("Test Kişi", "05551112233", TestYardimcisi.ADRES), 65);
    }

    private IadeTalebi yeni() {
        return new IadeTalebi("I-1", siparis, "Ürün hasarlı");
    }

    private IadeTalebi durumda(IadeDurumu durum) {
        IadeTalebi talep = yeni();
        switch (durum) {
            case BEKLIYOR -> { }
            case KARGODA -> talep.kabulEt("TK-1");
            case REDDEDILDI -> talep.reddet();
            case TAMAMLANDI -> { talep.kabulEt("TK-1"); talep.tamamla(); }
        }
        return talep;
    }

    @Test
    void yeniTalepGorevliOnayiBekler() {
        IadeTalebi talep = yeni();
        assertEquals(IadeDurumu.BEKLIYOR, talep.getDurum());
        assertEquals("I-1", talep.getNumara());
        assertEquals("Ürün hasarlı", talep.getNeden());
        assertSame(siparis, talep.getSiparis());
        assertNull(talep.getTakipNumarasi());
    }

    @Test
    void iadeTutariSiparisGenelToplamidir() {
        assertEquals(864, yeni().getIadeTutari());
    }

    @Test
    void kabulTakipNumarasiniKaydederVeKargodaYapar() {
        IadeTalebi talep = yeni();
        talep.kabulEt("TK-1010");
        assertEquals(IadeDurumu.KARGODA, talep.getDurum());
        assertEquals("TK-1010", talep.getTakipNumarasi());
    }

    @Test
    void kargodaOlanIadeTamamlanir() {
        IadeTalebi talep = durumda(IadeDurumu.KARGODA);
        talep.tamamla();
        assertEquals(IadeDurumu.TAMAMLANDI, talep.getDurum());
    }

    @Test
    void redDurumuReddedildiYapar() {
        IadeTalebi talep = yeni();
        talep.reddet();
        assertEquals(IadeDurumu.REDDEDILDI, talep.getDurum());
    }

    @ParameterizedTest(name = "{0} durumunda {1} -> izinli={2}")
    @CsvSource({
        "BEKLIYOR, kabul, true", "BEKLIYOR, red, true", "BEKLIYOR, tamamla, false",
        "KARGODA, kabul, false", "KARGODA, red, false", "KARGODA, tamamla, true",
        "REDDEDILDI, kabul, false", "REDDEDILDI, red, false", "REDDEDILDI, tamamla, false",
        "TAMAMLANDI, kabul, false", "TAMAMLANDI, red, false", "TAMAMLANDI, tamamla, false"})
    @DisplayName("Durum gecis matrisi")
    void gecisMatrisi(IadeDurumu baslangic, String eylem, boolean izinli) {
        IadeTalebi talep = durumda(baslangic);
        Runnable islem = switch (eylem) {
            case "kabul" -> () -> talep.kabulEt("TK-5");
            case "red" -> talep::reddet;
            default -> talep::tamamla;
        };
        if (izinli) {
            assertDoesNotThrow(islem::run);
        } else {
            IllegalStateException hata = assertThrows(IllegalStateException.class, islem::run);
            assertEquals(eylem.equals("tamamla") ? "İade kargoda değil." : "İade onay beklemiyor.", hata.getMessage());
            assertEquals(baslangic, talep.getDurum(), "reddedilen gecis durumu degistirmemeli");
        }
    }
}
