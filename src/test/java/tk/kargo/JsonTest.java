package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Json: yazici ve form ayristirici")
class JsonTest {

    @Nested
    class Yaz {
        @Test
        void nullLiteraleDoner() {
            assertEquals("null", Json.yaz(null));
        }

        @Test
        void sayiVeMantiksalDegerlerTirnaksizYazilir() {
            assertEquals("42", Json.yaz(42));
            assertEquals("-3.5", Json.yaz(-3.5));
            assertEquals("true", Json.yaz(true));
            assertEquals("false", Json.yaz(false));
        }

        @Test
        void enumAdiMetinOlarakYazilir() {
            assertEquals("\"KABUL_EDILDI\"", Json.yaz(KargoDurumu.KABUL_EDILDI));
        }

        @ParameterizedTest(name = "\"{0}\" kacislanir")
        @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "düz metin|\"düz metin\"",
            "çift \" tırnak|\"çift \\\" tırnak\"",
            "ters \\ eğik|\"ters \\\\ eğik\"",
            "Türkçe şğüöçı İ|\"Türkçe şğüöçı İ\"",
        })
        void metinKacisi(String girdi, String beklenen) {
            assertEquals(beklenen, Json.yaz(girdi));
        }

        @Test
        void kontrolKarakterleriKacislanir() {
            assertEquals("\"a\\nb\\rc\\td\"", Json.yaz("a\nb\rc\td"));
            assertEquals("\"\\u0001\\u001f\"", Json.yaz("\u0001\u001f"));
            assertEquals("\" \"", Json.yaz(" "), "bosluk (0x20) kacislanmaz");
        }

        @Test
        void bosMapVeListe() {
            assertEquals("{}", Json.yaz(Map.of()));
            assertEquals("[]", Json.yaz(List.of()));
        }

        @Test
        void mapEklemeSirasiylaYazilir() {
            Map<String, Object> harita = new LinkedHashMap<>();
            harita.put("ad", "Ali");
            harita.put("yas", 30);
            harita.put("aktif", true);
            harita.put("not", null);
            assertEquals("{\"ad\":\"Ali\",\"yas\":30,\"aktif\":true,\"not\":null}", Json.yaz(harita));
        }

        @Test
        void mapAnahtarlariDaKacislanir() {
            Map<String, Object> harita = new LinkedHashMap<>();
            harita.put("a\"b", 1);
            assertEquals("{\"a\\\"b\":1}", Json.yaz(harita));
        }

        @Test
        void icIceYapilarYazilir() {
            Map<String, Object> harita = new LinkedHashMap<>();
            harita.put("liste", List.of(1, "iki", List.of(true)));
            harita.put("ic", Map.of("k", "v"));
            assertEquals("{\"liste\":[1,\"iki\",[true]],\"ic\":{\"k\":\"v\"}}", Json.yaz(harita));
        }

        @Test
        void bilinmeyenNesneToStringIleYazilir() {
            assertEquals("\"x\"", Json.yaz(new Object() {
                @Override public String toString() { return "x"; }
            }));
        }
    }

    @Nested
    class Form {
        @Test
        void anahtarDegerCiftleriAyristirilir() {
            Map<String, String> sonuc = Json.form("a=1&b=2&c=3");
            assertEquals(Map.of("a", "1", "b", "2", "c", "3"), sonuc);
            assertEquals(List.of("a", "b", "c"), List.copyOf(sonuc.keySet()), "sira korunmali");
        }

        @ParameterizedTest(name = "\"{0}\" bos sonuc verir")
        @NullAndEmptySource
        @ValueSource(strings = {" ", "   "})
        void bosGirdiBosHaritaDoner(String ham) {
            assertTrue(Json.form(ham).isEmpty());
        }

        @Test
        void urlKodlamasiCozulur() {
            Map<String, String> sonuc = Json.form("ad=Ay%C5%9Fe+Y%C4%B1lmaz&not=%26%3D");
            assertEquals("Ayşe Yılmaz", sonuc.get("ad"));
            assertEquals("&=", sonuc.get("not"));
        }

        @Test
        void degersizAnahtarBosDegerAlir() {
            assertEquals("", Json.form("bayrak").get("bayrak"));
            assertEquals("", Json.form("bos=").get("bos"));
        }

        @Test
        void bosParcalarAtlanir() {
            assertEquals(Map.of("a", "1", "b", "2"), Json.form("&a=1&&b=2&"));
        }

        @Test
        void degerIcindekiEsittirKorunur() {
            assertEquals("x=y", Json.form("a=x=y").get("a"));
        }

        @Test
        void ayniAnahtarSondakiDegeriKullanir() {
            assertEquals("2", Json.form("a=1&a=2").get("a"));
        }
    }

    @org.junit.jupiter.api.Test
    void bozukKodlamaIcAyrintiSizdirmaz() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> Json.form("urunId=%"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("İstek verisi hatalı kodlanmış.");
    }
}
