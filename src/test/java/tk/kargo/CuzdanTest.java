package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Cuzdan: para yukleme ve odeme kurallari")
class CuzdanTest {
    private Cuzdan cuzdan;

    @BeforeEach
    void hazirla() {
        cuzdan = new Cuzdan();
    }

    @Test
    void yeniCuzdanBakiyesiSifirdir() {
        assertEquals(0, cuzdan.getBakiye());
        assertTrue(cuzdan.getHareketler().isEmpty());
    }

    @Test
    void paraYuklemeBakiyeyiArtirirVeHareketKaydeder() {
        cuzdan.paraYukle(100, "Yukleme");
        cuzdan.paraYukle(50, "Ikinci");
        assertEquals(150, cuzdan.getBakiye());
        List<ParaHareketi> hareketler = cuzdan.getHareketler();
        assertEquals(2, hareketler.size());
        assertEquals("Yukleme", hareketler.get(0).getAciklama());
        assertEquals(100, hareketler.get(0).getTutar());
        assertEquals(50, hareketler.get(1).getTutar());
    }

    @ParameterizedTest(name = "yukleme tutari {0} gecersiz")
    @ValueSource(ints = {0, -1, -100, Integer.MIN_VALUE})
    void sifirVeNegatifYuklemeReddedilir(int tutar) {
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
            () -> cuzdan.paraYukle(tutar, "x"));
        assertEquals("Tutar sıfırdan büyük olmalı.", hata.getMessage());
        assertEquals(0, cuzdan.getBakiye());
        assertTrue(cuzdan.getHareketler().isEmpty());
    }

    @Test
    void enKucukGecerliYuklemeBirTLdir() {
        cuzdan.paraYukle(1, "x");
        assertEquals(1, cuzdan.getBakiye());
    }

    @Test
    void bakiyeUstSiniriTamEsitlikteKabulEdilirBirFazlasiReddedilir() {
        cuzdan.paraYukle(10, "x");
        cuzdan.paraYukle(Integer.MAX_VALUE - 10, "tam sinir");
        assertEquals(Integer.MAX_VALUE, cuzdan.getBakiye());
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> cuzdan.paraYukle(1, "tasma"));
        assertEquals("Bakiye üst sınırı aşıldı.", hata.getMessage());
        assertEquals(Integer.MAX_VALUE, cuzdan.getBakiye());
        assertEquals(2, cuzdan.getHareketler().size());
    }

    @Test
    void sinirinBirAltiKabulEdilir() {
        cuzdan.paraYukle(10, "x");
        cuzdan.paraYukle(Integer.MAX_VALUE - 11, "sinirin bir alti");
        assertEquals(Integer.MAX_VALUE - 1, cuzdan.getBakiye());
    }

    @Test
    void odemeBakiyeyiDusururVeNegatifHareketYazar() {
        cuzdan.paraYukle(500, "x");
        cuzdan.odemeYap(120, "Siparis");
        assertEquals(380, cuzdan.getBakiye());
        ParaHareketi son = cuzdan.getHareketler().get(1);
        assertEquals(-120, son.getTutar());
        assertEquals("Siparis", son.getAciklama());
    }

    @Test
    void bakiyeninTamamiOdenebilir() {
        cuzdan.paraYukle(100, "x");
        cuzdan.odemeYap(100, "tam bakiye");
        assertEquals(0, cuzdan.getBakiye());
    }

    @Test
    void yetersizBakiyeMesajiGerekenVeMevcutTutariGosterir() {
        cuzdan.paraYukle(100, "x");
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
            () -> cuzdan.odemeYap(101, "fazla"));
        assertEquals("Yetersiz bakiye. Gereken: 101 TL, mevcut: 100 TL.", hata.getMessage());
        assertEquals(100, cuzdan.getBakiye());
        assertEquals(1, cuzdan.getHareketler().size(), "basarisiz odeme hareket birakmamali");
    }

    @ParameterizedTest(name = "odeme tutari {0} gecersiz")
    @ValueSource(ints = {0, -5})
    void sifirVeNegatifOdemeReddedilir(int tutar) {
        cuzdan.paraYukle(100, "x");
        assertThrows(IllegalArgumentException.class, () -> cuzdan.odemeYap(tutar, "x"));
        assertEquals(100, cuzdan.getBakiye());
    }

    @Test
    void hareketListesiDegistirilemez() {
        cuzdan.paraYukle(10, "x");
        List<ParaHareketi> liste = cuzdan.getHareketler();
        assertThrows(UnsupportedOperationException.class, () -> liste.add(new ParaHareketi("hile", 999)));
        assertThrows(UnsupportedOperationException.class, liste::clear);
    }

    @Test
    void hareketListesiAnlikGoruntudurSonrakiIslemleriYansitmaz() {
        cuzdan.paraYukle(10, "x");
        List<ParaHareketi> onceki = cuzdan.getHareketler();
        cuzdan.paraYukle(5, "y");
        assertEquals(1, onceki.size());
        assertEquals(2, cuzdan.getHareketler().size());
    }
}
