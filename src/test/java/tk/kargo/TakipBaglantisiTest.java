package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class TakipBaglantisiTest {
    private TakipBaglantisi baglanti;

    @BeforeEach
    void hazirla() {
        baglanti = new TakipBaglantisi();
    }

    @Test
    void olusturOnEkVeNumarayiBirlestirir() {
        assertEquals("takip/TK-1001", baglanti.olustur("TK-1001"));
    }

    @ParameterizedTest(name = "\"{0}\" -> {1}")
    @CsvSource(delimiter = '|', value = {
        "takip/TK-1001|TK-1001",
        "TAKIP/TK-1001|TK-1001",
        "Takip/tk-1001|TK-1001",
        "TK-1001|TK-1001",
        "tk-7|TK-7",
        "'  takip/TK-1002  '|TK-1002",
    })
    void gecerliGirdilerBuyukHarfliNumarayaCevrilir(String girdi, String beklenen) {
        assertEquals(beklenen, baglanti.numara(girdi));
    }

    @ParameterizedTest(name = "\"{0}\" gecersiz")
    @NullAndEmptySource
    @ValueSource(strings = {" ", "takip/", "takip/TK-", "TK-", "takip/TK-12a", "takip/XX-1001", "takip/TK1001",
        "http://takip/TK-1001", "TK-1001/ek", "takip/takip/TK-1001", "TK-10 01", "TK--1", "takip/TK-1001\nTK-2"})
    void gecersizGirdilerHataFirlatir(String girdi) {
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> baglanti.numara(girdi));
        assertEquals("Geçersiz takip bağlantısı.", hata.getMessage());
    }

    @Test
    void olusturulanBaglantiGeriCozulebilir() {
        assertEquals("TK-1234", baglanti.numara(baglanti.olustur("TK-1234")));
    }
}
