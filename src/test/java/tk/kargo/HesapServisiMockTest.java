package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("HesapServisi - yonetici dogrulamasi (Mockito)")
class HesapServisiMockTest {
    static {
        TestYardimcisi.rota();   // Byte Buddy deneysel modunu (JDK 25) mock olusmadan once ayarlar
    }

    @Mock
    private Hesap sahteYonetici;

    private HesapServisi servis;

    @BeforeEach
    void hazirla() {
        servis = new HesapServisi();
    }

    @Test
    @DisplayName("Rolu YONETICI gorunen ama serviste kayitli olmayan nesne yonetici sayilmaz")
    void kayitliOlmayanSahteYoneticiReddedilir() {
        when(sahteYonetici.getRol()).thenReturn(HesapRolu.YONETICI);
        when(sahteYonetici.getKullaniciAdi()).thenReturn("admin");

        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
            () -> servis.bakiyeYukle(sahteYonetici, "taha", 500));

        assertEquals("Bu işlem için yönetici girişi gerekli.", hata.getMessage());
        assertEquals(2500, servis.girisYap("taha", "fenerbahçe1907").getBakiye());
    }

    @Test
    @DisplayName("Musteri rolundeki hesap icin kullanici adina bile bakilmaz (kisa devre)")
    void musteriRoluKullaniciAdinaBakilmadanReddedilir() {
        when(sahteYonetici.getRol()).thenReturn(HesapRolu.MUSTERI);

        assertThrows(IllegalArgumentException.class, () -> servis.hesaplariGetir(sahteYonetici));

        verify(sahteYonetici, never()).getKullaniciAdi();
    }

    @Test
    @DisplayName("Gercek yonetici hesabi kabul edilir")
    void gercekYoneticiKabulEdilir() {
        Hesap yonetici = servis.girisYap("admin", "admin123");
        assertEquals(3, servis.hesaplariGetir(yonetici).size());
    }
}
