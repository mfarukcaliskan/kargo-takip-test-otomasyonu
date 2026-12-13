package tk.kargo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("KisiselBilgiMaskeleyici")
class KisiselBilgiMaskeleyiciTest {
    private KisiselBilgiMaskeleyici maskeleyici;

    @BeforeEach
    void hazirla() {
        maskeleyici = new KisiselBilgiMaskeleyici();
    }

    @Nested
    class Ad {
        @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
        @CsvSource(delimiter = '|', value = {
            "Ali|Al*",
            "Ali Veli|Al* Ve**",
            "Ayşe Yılmaz|Ay** Yı****",
            "Muhammed Faruk Çalışkan|Mu****** Fa*** Ça******",
            "Al|Al",
            "A|A",
            "'  Ali   Veli  '|Al* Ve**",
            "A1b|A*b",
        })
        void adIlkIkiHarfiGosterir(String girdi, String beklenen) {
            assertEquals(beklenen, maskeleyici.ad(girdi));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" ", "   ", "\t"})
        void bosAdIkiYildizDoner(String girdi) {
            assertEquals("**", maskeleyici.ad(girdi));
        }

        @Test
        void tamAdHicbirZamanSonucaSizmaz() {
            String sonuc = maskeleyici.ad("Taha Göktuğ Karaca");
            assertThat(sonuc).doesNotContain("Taha", "Göktuğ", "Karaca");
            assertEquals("Ta** Gö**** Ka****", sonuc);
        }
    }

    @Nested
    class Telefon {
        @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
        @CsvSource({
            "05000000001, 05*********",
            "05551112233, 05*********",
            "055, 05*",
            "05, 05",
            "5, 5",
        })
        void ilkIkiHaneGorunur(String girdi, String beklenen) {
            assertEquals(beklenen, maskeleyici.telefon(girdi));
        }

        @ParameterizedTest
        @NullAndEmptySource
        void bosTelefonIkiYildizDoner(String girdi) {
            assertEquals("**", maskeleyici.telefon(girdi));
        }

        @Test
        void uzunlukKorunur() {
            assertEquals(11, maskeleyici.telefon("05000000001").length());
        }
    }

    @Nested
    class Adres {
        @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
        @CsvSource(delimiter = '|', value = {
            "Malatya Merkez|Ma***** ****** / Malatya",
            "Ab|Ab / Malatya",
            "A|A / Malatya",
            "12 Sokak|** So*** / Malatya",
        })
        void adresIlkIkiHarfiGosterirVeMalatyaEkler(String girdi, String beklenen) {
            // rakamlar yildizlanir, bosluklar korunur, ilk iki HARF gorunur
            assertEquals(beklenen, maskeleyici.adres(girdi));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" ", "\t "})
        void bosAdresVarsayilanDoner(String girdi) {
            assertEquals("** / Malatya", maskeleyici.adres(girdi));
        }

        @Test
        void tamAdresSizmaz() {
            String sonuc = maskeleyici.adres(TestYardimcisi.ADRES);
            assertThat(sonuc).doesNotContain("Battalgazi", "Fırat", "Atatürk", "15").endsWith(" / Malatya");
        }
    }
}
