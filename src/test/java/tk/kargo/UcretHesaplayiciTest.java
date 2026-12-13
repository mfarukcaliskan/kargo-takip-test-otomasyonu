package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("UcretHesaplayici: ucret = 50 + ceil(kg) * 15, gecerli aralik (0, 30]")
class UcretHesaplayiciTest {
    private static final String HATA_MESAJI = "Ağırlık 0 ile 30 kg arasında olmalı.";
    private UcretHesaplayici hesaplayici;

    @BeforeEach
    void hazirla() {
        hesaplayici = new UcretHesaplayici();
    }

    @Nested
    @DisplayName("Sinir deger analizi")
    class SinirDegerler {
        @ParameterizedTest(name = "{0} kg -> {1} TL")
        @CsvSource({
            "0.0001, 65",   // alt sinirin hemen ustu
            "0.5,    65",
            "1,      65",   // 1 kg tam sinir (ayni dilim)
            "1.0001, 80",   // 1 kg'in hemen ustu -> sonraki dilim
            "2,      80",
            "2.0001, 95",
            "29.9999, 500", // ust sinirin hemen alti
            "30,     500"   // ust sinir tam esitlik (gecerli)
        })
        void gecerliSinirlardaDogruUcret(double agirlik, int beklenen) {
            assertEquals(beklenen, hesaplayici.hesapla(agirlik));
        }

        @ParameterizedTest(name = "{0} kg gecersiz")
        @ValueSource(doubles = {0.0, -0.0, -0.0001, -1, -30, 30.0001, 31, 1000, Double.MAX_VALUE,
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
        void gecersizAgirlikHataFirlatir(double agirlik) {
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> hesaplayici.hesapla(agirlik));
            assertEquals(HATA_MESAJI, hata.getMessage());
        }

        @Test
        void enKucukPozitifDegerGecerlidir() {
            assertEquals(65, hesaplayici.hesapla(Double.MIN_VALUE));
        }
    }

    @Nested
    @DisplayName("Esdeger siniflar")
    class EsdegerSiniflar {
        @ParameterizedTest(name = "{0} kg -> {1} TL")
        @CsvSource({"3, 95", "5, 125", "10, 200", "15, 275", "20, 350", "25, 425", "29, 485"})
        void tamKilolarFormuluSaglar(double agirlik, int beklenen) {
            assertEquals(beklenen, hesaplayici.hesapla(agirlik));
        }

        @ParameterizedTest(name = "{0} ve {1} kg ayni dilim ({2} TL)")
        @MethodSource("ayniDilimGruplari")
        void ayniKiloDilimindeUcretAyniDir(double kucuk, double buyuk, int beklenen) {
            assertEquals(beklenen, hesaplayici.hesapla(kucuk));
            assertEquals(beklenen, hesaplayici.hesapla(buyuk));
        }

        static Stream<Arguments> ayniDilimGruplari() {
            return Stream.of(
                Arguments.of(0.1, 1.0, 65),
                Arguments.of(1.01, 2.0, 80),
                Arguments.of(9.01, 10.0, 200),
                Arguments.of(29.01, 30.0, 500));
        }
    }

    @Test
    @DisplayName("Ucret agirlikla azalmaz ve her tam kilo icin 15 TL artar")
    void ucretTekduzeArtar() {
        int onceki = hesaplayici.hesapla(0.5);
        for (int kg = 1; kg <= 30; kg++) {
            int simdiki = hesaplayici.hesapla(kg);
            assertTrue(simdiki >= onceki, kg + " kg icin ucret dustu");
            onceki = simdiki;
        }
        assertEquals(15, hesaplayici.hesapla(30) - hesaplayici.hesapla(29));
    }
}
