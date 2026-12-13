package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SepetKalemiTest {
    private final Urun urun = new Urun(1, "Kulaklık", "Günlük", 799, 0.4);

    @Test
    void tutarVeAgirlikAdetleCarpilir() {
        SepetKalemi kalem = new SepetKalemi(urun, 3);
        assertEquals(2397, kalem.getTutar());
        assertEquals(1.2, kalem.getAgirlikKg(), 1e-9);
        assertSame(urun, kalem.getUrun());
        assertEquals(3, kalem.getAdet());
    }

    @ParameterizedTest(name = "adet {0} gecerli")
    @ValueSource(ints = {1, 2, 19, 20})
    void gecerliAdetAraligi(int adet) {
        assertEquals(adet, new SepetKalemi(urun, adet).getAdet());
    }

    @ParameterizedTest(name = "adet {0} gecersiz")
    @ValueSource(ints = {0, -1, 21, 22, Integer.MAX_VALUE})
    void gecersizAdetReddedilir(int adet) {
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> new SepetKalemi(urun, adet));
        assertEquals("Ürün adedi 1 ile 20 arasında olmalı.", hata.getMessage());
    }

    @Test
    void nullUrunReddedilir() {
        assertThrows(IllegalArgumentException.class, () -> new SepetKalemi(null, 1));
    }
}
