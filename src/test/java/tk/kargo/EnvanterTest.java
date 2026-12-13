package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EnvanterTest {
    private Envanter envanter;
    private Urun kulaklik;
    private Urun termos;

    @BeforeEach
    void hazirla() {
        envanter = new Envanter();
        kulaklik = new Urun(1, "Kulaklık", "", 799, 0.4);
        termos = new Urun(3, "Termos", "", 399, 0.6);
    }

    @Test
    void bosEnvanterdeAdetSifirdir() {
        assertEquals(0, envanter.getAdet(kulaklik));
        assertTrue(envanter.getUrunler().isEmpty());
    }

    @Test
    void ayniUrunEklemeleriToplanir() {
        envanter.ekle(kulaklik, 2);
        envanter.ekle(kulaklik, 3);
        assertEquals(5, envanter.getAdet(kulaklik));
        assertEquals(1, envanter.getUrunler().size());
    }

    @Test
    void farkliUrunlerAyriTutulur() {
        envanter.ekle(kulaklik, 1);
        envanter.ekle(termos, 4);
        assertEquals(1, envanter.getAdet(kulaklik));
        assertEquals(4, envanter.getAdet(termos));
    }

    @Test
    void eklemedeNullUrunReddedilir() {
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> envanter.ekle(null, 1));
        assertEquals("Geçerli ürün ve adet girin.", hata.getMessage());
    }

    @ParameterizedTest(name = "ekleme adedi {0} gecersiz")
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void eklemedeSifirVeNegatifAdetReddedilir(int adet) {
        assertThrows(IllegalArgumentException.class, () -> envanter.ekle(kulaklik, adet));
        assertEquals(0, envanter.getAdet(kulaklik));
    }

    @Test
    void cikarmaAdediAzaltir() {
        envanter.ekle(kulaklik, 5);
        envanter.cikar(kulaklik, 2);
        assertEquals(3, envanter.getAdet(kulaklik));
    }

    @Test
    void tamAdetCikarilincaUrunListedenSilinir() {
        envanter.ekle(kulaklik, 2);
        envanter.cikar(kulaklik, 2);
        assertEquals(0, envanter.getAdet(kulaklik));
        assertFalse(envanter.getUrunler().containsKey(kulaklik));
    }

    @Test
    void fazlaAdetCikarmaReddedilirVeStokDegismez() {
        envanter.ekle(kulaklik, 2);
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> envanter.cikar(kulaklik, 3));
        assertEquals("Envanterde yeterli ürün yok.", hata.getMessage());
        assertEquals(2, envanter.getAdet(kulaklik));
    }

    @Test
    void olmayanUrunuCikarmaReddedilir() {
        assertThrows(IllegalArgumentException.class, () -> envanter.cikar(termos, 1));
        assertThrows(IllegalArgumentException.class, () -> envanter.cikar(null, 1));
    }

    @ParameterizedTest(name = "cikarma adedi {0} gecersiz")
    @ValueSource(ints = {0, -1})
    void cikarmadaSifirVeNegatifAdetReddedilir(int adet) {
        envanter.ekle(kulaklik, 2);
        assertThrows(IllegalArgumentException.class, () -> envanter.cikar(kulaklik, adet));
        assertEquals(2, envanter.getAdet(kulaklik));
    }

    @Test
    void urunHaritasiDegistirilemezVeAnlikGoruntudur() {
        envanter.ekle(kulaklik, 1);
        Map<Urun, Integer> harita = envanter.getUrunler();
        assertThrows(UnsupportedOperationException.class, () -> harita.put(termos, 5));
        assertThrows(UnsupportedOperationException.class, harita::clear);
        envanter.ekle(termos, 1);
        assertEquals(1, harita.size());
    }
}
