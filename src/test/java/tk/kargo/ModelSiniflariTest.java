package tk.kargo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("Kucuk model siniflari ve enum'lar")
class ModelSiniflariTest {

    @Nested
    class Kullanicilar {
        @Test
        void gondericiRoluVeToString() {
            Gonderici g = new Gonderici("Ali Veli", "05551112233");
            assertEquals("Gönderici", g.getRol());
            assertEquals("Gönderici: Ali Veli (05551112233)", g.toString());
        }

        @Test
        void aliciAdresiTasir() {
            Alici a = new Alici("Ayşe Yılmaz", "05554445566", "Malatya Merkez");
            assertEquals("Alıcı", a.getRol());
            assertEquals("Malatya Merkez", a.getAdres());
            assertEquals("Ayşe Yılmaz", a.getAd());
            assertEquals("05554445566", a.getTelefon());
        }

        @Test
        void gorevliRolu() {
            assertEquals("Kargo görevlisi", new Gorevli("Faruk", "05000000003").getRol());
        }

        @Test
        void hepsiAyniAtaSinifindandir() {
            assertThat(new Gonderici("a", "1")).isInstanceOf(Kullanici.class);
            assertThat(new Alici("a", "1", "x")).isInstanceOf(Kullanici.class);
            assertThat(new Gorevli("a", "1")).isInstanceOf(Kullanici.class);
        }
    }

    @Nested
    class Hareketler {
        @Test
        void kargoHareketiIkiArgumanliKurucuKonumuBosBirakir() {
            KargoHareketi h = new KargoHareketi(KargoDurumu.KABUL_EDILDI, "Açıklama");
            assertEquals("", h.getKonum());
            assertEquals("Açıklama", h.getAciklama());
            assertEquals(KargoDurumu.KABUL_EDILDI, h.getDurum());
            assertNotNull(h.getZamanDegeri());
        }

        @Test
        void kargoHareketiZamanBicimi() {
            KargoHareketi h = new KargoHareketi(KargoDurumu.TRANSFERDE, "Aktarma", "Konuma ulaştı.");
            assertEquals("Aktarma", h.getKonum());
            assertThat(h.getZaman()).matches("\\d{2}\\.\\d{2}\\.\\d{4} \\d{2}:\\d{2}");
        }

        @Test
        void paraHareketiDegerleriniTasir() {
            ParaHareketi p = new ParaHareketi("Yükleme", -50);
            assertEquals("Yükleme", p.getAciklama());
            assertEquals(-50, p.getTutar());
            assertThat(p.getZaman()).matches("\\d{2}\\.\\d{2}\\.\\d{4} \\d{2}:\\d{2}");
        }

        @Test
        void bildirimOkunmamisBaslarVeIsaretlenir() {
            Bildirim b = new Bildirim("05551112233", "Merhaba");
            assertFalse(b.okunduMu());
            assertEquals("05551112233", b.getTelefon());
            assertEquals("Merhaba", b.getMesaj());
            assertThat(b.getZaman()).matches("\\d{2}\\.\\d{2}\\.\\d{4} \\d{2}:\\d{2}");
            b.okunduIsaretle();
            assertTrue(b.okunduMu());
            b.okunduIsaretle();
            assertTrue(b.okunduMu(), "tekrar isaretleme durumu bozmaz");
        }
    }

    @Test
    void konumDegerleriniTasir() {
        Konum k = new Konum("TK Mağaza", 38.356, 38.256);
        assertEquals("TK Mağaza", k.getAd());
        assertEquals(38.356, k.getEnlem(), 0.0);
        assertEquals(38.256, k.getBoylam(), 0.0);
    }

    @Test
    void urunDegerleriniTasir() {
        Urun u = new Urun(7, "Termos", "Sıcak içecek", 399, 0.6);
        assertEquals(7, u.getId());
        assertEquals("Termos", u.getAd());
        assertEquals("Sıcak içecek", u.getAciklama());
        assertEquals(399, u.getFiyat());
        assertEquals(0.6, u.getAgirlikKg(), 0.0);
    }

    @Test
    void uygulamaVerisiBilesenleriDonerir() {
        KargoSistemi sistem = new KargoSistemi();
        HesapServisi hesaplar = new HesapServisi();
        UygulamaVerisi veri = new UygulamaVerisi(sistem, hesaplar);
        assertSame(sistem, veri.getKargoSistemi());
        assertSame(hesaplar, veri.getHesapServisi());
    }

    @Nested
    @DisplayName("Enum basliklari")
    class Enumlar {
        @ParameterizedTest @EnumSource(KargoDurumu.class)
        void kargoDurumuBasligi(KargoDurumu d) { assertThat(d.getBaslik()).isNotBlank(); }

        @ParameterizedTest @EnumSource(SiparisDurumu.class)
        void siparisDurumuBasligi(SiparisDurumu d) { assertThat(d.getBaslik()).isNotBlank(); }

        @ParameterizedTest @EnumSource(IadeDurumu.class)
        void iadeDurumuBasligi(IadeDurumu d) { assertThat(d.getBaslik()).isNotBlank(); }

        @ParameterizedTest @EnumSource(GonderiDurumu.class)
        void gonderiDurumuBasligi(GonderiDurumu d) { assertThat(d.getBaslik()).isNotBlank(); }

        @ParameterizedTest @EnumSource(OdemeTipi.class)
        void odemeTipiBasligi(OdemeTipi d) { assertThat(d.getBaslik()).isNotBlank(); }

        @ParameterizedTest @EnumSource(HesapRolu.class)
        void hesapRoluBasligi(HesapRolu d) { assertThat(d.getBaslik()).isNotBlank(); }

        @Test
        void kargoDurumuBasliklariBenzersizdir() {
            assertEquals(KargoDurumu.values().length,
                java.util.Arrays.stream(KargoDurumu.values()).map(KargoDurumu::getBaslik).distinct().count());
        }

        @Test
        void baziBasliklarTam() {
            assertEquals("Teslim edildi", KargoDurumu.TESLIM_EDILDI.getBaslik());
            assertEquals("Şubeden alacağım", TeslimatTercihi.SUBEDEN.getBaslik());
            assertEquals("Gönderici öder", OdemeTipi.GONDERICI.getBaslik());
            assertEquals("Alıcı öder", OdemeTipi.ALICI.getBaslik());
        }
    }
}
