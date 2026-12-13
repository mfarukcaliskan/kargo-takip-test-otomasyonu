package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Sepet: urun basina en fazla 20 adet, toplam agirlik en fazla 30 kg")
class SepetTest {
    private Sepet sepet;
    private Urun hafif;   // 0.5 kg, 10 TL
    private Urun agir;    // 1.5 kg, 100 TL
    private Urun agir2;   // 1.5 kg, 100 TL

    @BeforeEach
    void hazirla() {
        sepet = new Sepet();
        hafif = new Urun(1, "Hafif", "", 10, 0.5);
        agir = new Urun(2, "Ağır", "", 100, 1.5);
        agir2 = new Urun(3, "Ağır 2", "", 100, 1.5);
    }

    @Test
    void yeniSepetBostur() {
        assertTrue(sepet.bosMu());
        assertEquals(0, sepet.getUrunTutari());
        assertEquals(0.0, sepet.getAgirlikKg(), 0.0);
        assertEquals(0, sepet.getKargoUcreti(), "bos sepetin kargo ucreti 0 olmali");
        assertEquals(0, sepet.getGenelToplam());
    }

    @Test
    void urunEklenincetutarAgirlikVeUcretHesaplanir() {
        sepet.ekle(hafif, 4);   // 40 TL, 2 kg
        sepet.ekle(agir, 1);    // 100 TL, 1.5 kg
        assertFalse(sepet.bosMu());
        assertEquals(140, sepet.getUrunTutari());
        assertEquals(3.5, sepet.getAgirlikKg(), 1e-9);
        assertEquals(50 + 4 * 15, sepet.getKargoUcreti());   // ceil(3.5)=4
        assertEquals(140 + 110, sepet.getGenelToplam());
    }

    @Test
    void ayniUrunAdetleriBirlesir() {
        sepet.ekle(hafif, 2);
        sepet.ekle(hafif, 3);
        List<SepetKalemi> kalemler = sepet.getKalemler();
        assertEquals(1, kalemler.size());
        assertEquals(5, kalemler.get(0).getAdet());
    }

    @Nested
    @DisplayName("Urun basina 20 adet siniri")
    class AdetSiniri {
        @ParameterizedTest(name = "tek seferde {0} adet")
        @ValueSource(ints = {1, 19, 20})
        void sinirinIcindeKabulEdilir(int adet) {
            sepet.ekle(hafif, adet);
            assertEquals(adet, sepet.getKalemler().get(0).getAdet());
        }

        @ParameterizedTest(name = "tek seferde {0} adet reddedilir")
        @ValueSource(ints = {21, 100})
        void sinirinUstuReddedilir(int adet) {
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> sepet.ekle(hafif, adet));
            assertEquals("Bir üründen en fazla 20 adet eklenebilir.", hata.getMessage());
            assertTrue(sepet.bosMu());
        }

        @ParameterizedTest(name = "adet {0} gecersiz")
        @ValueSource(ints = {0, -1, -20})
        void sifirVeNegatifAdetReddedilir(int adet) {
            assertThrows(IllegalArgumentException.class, () -> sepet.ekle(hafif, adet));
            assertTrue(sepet.bosMu());
        }

        @ParameterizedTest(name = "{0} + {1} adet -> kabul={2}")
        @CsvSource({"10, 10, true", "19, 1, true", "20, 1, false", "10, 11, false", "1, 20, false"})
        void birikenAdetlerdeToplamSiniriUygulanir(int ilk, int ikinci, boolean kabul) {
            sepet.ekle(hafif, ilk);
            if (kabul) {
                sepet.ekle(hafif, ikinci);
                assertEquals(ilk + ikinci, sepet.getKalemler().get(0).getAdet());
            } else {
                assertThrows(IllegalArgumentException.class, () -> sepet.ekle(hafif, ikinci));
                assertEquals(ilk, sepet.getKalemler().get(0).getAdet(), "reddedilen ekleme sepeti degistirmemeli");
            }
        }

        @Test
        void nullUrunReddedilir() {
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> sepet.ekle(null, 1));
            assertEquals("Ürün seçin.", hata.getMessage());
        }
    }

    @Nested
    @DisplayName("Toplam 30 kg siniri")
    class AgirlikSiniri {
        @Test
        void tamOtuzKgKabulEdilir() {
            sepet.ekle(agir, 19);   // 28.5 kg
            sepet.ekle(agir2, 1);   // 30.0 kg tam esitlik
            assertEquals(30.0, sepet.getAgirlikKg(), 1e-9);
            assertEquals(500, sepet.getKargoUcreti());
        }

        @Test
        void otuzKgiAsanEklemeReddedilirVeSepetDegismez() {
            sepet.ekle(agir, 20);   // 30.0 kg
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> sepet.ekle(hafif, 1));
            assertEquals("Ağırlık 0 ile 30 kg arasında olmalı.", hata.getMessage());
            assertEquals(30.0, sepet.getAgirlikKg(), 1e-9);
            assertEquals(1, sepet.getKalemler().size());
        }

        @Test
        void otuzKgin500GramUstuReddedilir() {
            sepet.ekle(agir, 19);   // 28.5
            sepet.ekle(hafif, 3);   // 30.0
            assertThrows(IllegalArgumentException.class, () -> sepet.ekle(hafif, 1)); // 30.5
            assertEquals(30.0, sepet.getAgirlikKg(), 1e-9);
        }
    }

    @Test
    void cikarUrunuSepettenSiler() {
        sepet.ekle(hafif, 2);
        sepet.ekle(agir, 1);
        sepet.cikar(hafif);
        assertEquals(1, sepet.getKalemler().size());
        assertEquals(agir, sepet.getKalemler().get(0).getUrun());
    }

    @Test
    void sepettekiOlmayanUrunuCikarmakHataVermez() {
        assertDoesNotThrow(() -> sepet.cikar(hafif));
    }

    @Test
    void temizleSepetiBosaltir() {
        sepet.ekle(hafif, 2);
        sepet.temizle();
        assertTrue(sepet.bosMu());
        assertEquals(0, sepet.getKargoUcreti());
    }

    @Test
    void kalemListesiDegistirilemez() {
        sepet.ekle(hafif, 1);
        List<SepetKalemi> kalemler = sepet.getKalemler();
        assertThrows(UnsupportedOperationException.class, () -> kalemler.add(new SepetKalemi(agir, 1)));
        assertThrows(UnsupportedOperationException.class, kalemler::clear);
    }

    @Test
    void eklemeSirasiKorunur() {
        sepet.ekle(agir, 1);
        sepet.ekle(hafif, 1);
        sepet.ekle(agir2, 1);
        assertEquals(List.of(agir, hafif, agir2), sepet.getKalemler().stream().map(SepetKalemi::getUrun).toList());
    }
}
