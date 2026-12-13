package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HesapTest {
    private Hesap hesap;
    private Urun kulaklik;

    @BeforeEach
    void hazirla() {
        hesap = new Hesap("test", "gizli", "Test Kişi", "05551112233", HesapRolu.MUSTERI);
        kulaklik = new Urun(1, "Kulaklık", "", 799, 0.4);
    }

    @Test
    void kimlikBilgileriAynenDoner() {
        assertEquals("test", hesap.getKullaniciAdi());
        assertEquals("Test Kişi", hesap.getAd());
        assertEquals("05551112233", hesap.getTelefon());
        assertEquals(HesapRolu.MUSTERI, hesap.getRol());
    }

    @Test
    void parolaBuyukKucukHarfeDuyarliKarsilastirilir() {
        assertTrue(hesap.parolaDogruMu("gizli"));
        assertFalse(hesap.parolaDogruMu("Gizli"));
        assertFalse(hesap.parolaDogruMu(""));
        assertFalse(hesap.parolaDogruMu(null));
    }

    @Test
    void sepetIslemleriSepeteDevredilir() {
        assertTrue(hesap.sepetBosMu());
        hesap.sepeteEkle(kulaklik, 2);
        assertFalse(hesap.sepetBosMu());
        assertEquals(1598, hesap.getSepetUrunTutari());
        assertEquals(0.8, hesap.getSepetAgirligi(), 1e-9);
        assertEquals(65, hesap.getSepetKargoUcreti());
        assertEquals(1663, hesap.getSepetGenelToplam());
        assertEquals(2, hesap.getSepetKalemleri().get(0).getAdet());
        hesap.sepettenCikar(kulaklik);
        assertTrue(hesap.sepetBosMu());
    }

    @Test
    void sepetiTemizleSepetiBosaltir() {
        hesap.sepeteEkle(kulaklik, 1);
        hesap.sepetiTemizle();
        assertTrue(hesap.sepetBosMu());
    }

    @Test
    void sepetLimitiHesapUzerindenDeUygulanir() {
        assertThrows(IllegalArgumentException.class, () -> hesap.sepeteEkle(kulaklik, 21));
        assertTrue(hesap.sepetBosMu());
    }

    @Test
    void cuzdanIslemleriCuzdanaDevredilir() {
        hesap.paraYukle(1000, "Yükleme");
        hesap.odemeYap(300, "Alışveriş");
        assertEquals(700, hesap.getBakiye());
        assertEquals(2, hesap.getParaHareketleri().size());
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> hesap.odemeYap(701, "x"));
        assertTrue(hata.getMessage().startsWith("Yetersiz bakiye"));
    }

    @Test
    void envanterIslemleriEnvantereDevredilir() {
        hesap.envantereEkle(kulaklik, 3);
        hesap.envanterdenCikar(kulaklik, 1);
        assertEquals(2, hesap.getEnvanterAdet(kulaklik));
        Map<Urun, Integer> urunler = hesap.getEnvanterUrunleri();
        assertEquals(Map.of(kulaklik, 2), urunler);
        assertThrows(UnsupportedOperationException.class, urunler::clear);
    }

    @Test
    void getterlarDegistirilemezKoleksiyonDoner() {
        List<ParaHareketi> hareketler = hesap.getParaHareketleri();
        assertThrows(UnsupportedOperationException.class, hareketler::clear);
        List<SepetKalemi> kalemler = hesap.getSepetKalemleri();
        assertThrows(UnsupportedOperationException.class, kalemler::clear);
    }
}
