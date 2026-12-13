package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Hesap bagimliligi Mockito ile taklit edilerek KargoSistemi'nin odeme/sepet etkilesimleri dogrulanir. */
@ExtendWith(MockitoExtension.class)
@DisplayName("KargoSistemi - Mockito ile etkilesim testleri")
class KargoSistemiMockTest {
    static {
        TestYardimcisi.rota();   // Byte Buddy deneysel modunu (JDK 25) mock olusmadan once ayarlar
    }

    @Mock
    private Hesap hesap;

    private KargoSistemi sistem;
    private Urun kulaklik;

    @BeforeEach
    void hazirla() {
        sistem = new KargoSistemi();
        kulaklik = sistem.getUrunler().get(0);
    }

    @Test
    @DisplayName("Basarili siparis: odeme tek sefer, dogru tutar ve aciklamayla yapilir; sepet temizlenir")
    void basariliSiparisOdemeyiTekSeferYapar() {
        when(hesap.getRol()).thenReturn(HesapRolu.MUSTERI);
        when(hesap.sepetBosMu()).thenReturn(false);
        when(hesap.getSepetKalemleri()).thenReturn(List.of(new SepetKalemi(kulaklik, 1)));
        when(hesap.getAd()).thenReturn("Mock Müşteri");
        when(hesap.getTelefon()).thenReturn("05551112233");

        Siparis siparis = sistem.sepettenSiparisOlustur(hesap, TestYardimcisi.ADRES);

        ArgumentCaptor<Integer> tutar = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<String> aciklama = ArgumentCaptor.forClass(String.class);
        verify(hesap, times(1)).odemeYap(tutar.capture(), aciklama.capture());
        assertEquals(864, tutar.getValue());
        assertEquals("S-101 mağaza siparişi", aciklama.getValue());
        verify(hesap).sepetiTemizle();
        assertEquals(List.of(siparis), sistem.getSiparisler());
        assertEquals("Mock Müşteri", siparis.getAlici().getAd());
    }

    @Test
    @DisplayName("Musteri olmayan hesap: odeme yapilmaz, sepet temizlenmez")
    void musteriOlmayanHesapIcinOdemeYapilmaz() {
        when(hesap.sepetBosMu()).thenReturn(false);
        when(hesap.getSepetKalemleri()).thenReturn(List.of(new SepetKalemi(kulaklik, 1)));
        when(hesap.getRol()).thenReturn(HesapRolu.GOREVLI);

        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
            () -> sistem.sepettenSiparisOlustur(hesap, TestYardimcisi.ADRES));

        assertEquals("Bu işlem için müşteri girişi gerekli.", hata.getMessage());
        verify(hesap, never()).odemeYap(anyInt(), anyString());
        verify(hesap, never()).sepetiTemizle();
    }

    @Test
    @DisplayName("Gecersiz adres: odeme yapilmadan reddedilir")
    void gecersizAdreseOdemeYapilmaz() {
        when(hesap.sepetBosMu()).thenReturn(false);
        when(hesap.getSepetKalemleri()).thenReturn(List.of(new SepetKalemi(kulaklik, 1)));
        when(hesap.getRol()).thenReturn(HesapRolu.MUSTERI);

        assertThrows(IllegalArgumentException.class, () -> sistem.sepettenSiparisOlustur(hesap, "Kısa adres"));

        verify(hesap, never()).odemeYap(anyInt(), anyString());
        verify(hesap, never()).sepetiTemizle();
    }

    @Test
    @DisplayName("Odeme basarisiz olursa siparis kaydedilmez, bildirim gitmez, sepet korunur")
    void odemeHatasindaHicbirYanEtkiKalmaz() {
        when(hesap.sepetBosMu()).thenReturn(false);
        when(hesap.getSepetKalemleri()).thenReturn(List.of(new SepetKalemi(kulaklik, 1)));
        when(hesap.getRol()).thenReturn(HesapRolu.MUSTERI);
        when(hesap.getAd()).thenReturn("Mock Müşteri");
        when(hesap.getTelefon()).thenReturn("05551112233");
        doThrow(new IllegalArgumentException("Yetersiz bakiye.")).when(hesap).odemeYap(anyInt(), anyString());

        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
            () -> sistem.sepettenSiparisOlustur(hesap, TestYardimcisi.ADRES));

        assertEquals("Yetersiz bakiye.", hata.getMessage());
        assertTrue(sistem.getSiparisler().isEmpty());
        verify(hesap, never()).sepetiTemizle();
        assertEquals(0, sistem.bildirimleriGetir(new Hesap("x", "1234", "Mock Müşteri", "05551112233", HesapRolu.MUSTERI)).size());
    }

    @Test
    @DisplayName("Bos sepet: hesapla baska hicbir etkilesim olmaz")
    void bosSepettenSonraBaskaEtkilesimOlmaz() {
        when(hesap.sepetBosMu()).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> sistem.sepettenSiparisOlustur(hesap, TestYardimcisi.ADRES));

        verify(hesap).sepetBosMu();
        verifyNoMoreInteractions(hesap);
    }

    @Test
    @DisplayName("Reddedilen siparis ucreti siparisi veren hesaba, dogru aciklamayla iade edilir")
    void siparisRedUcretiIadeEder() {
        when(hesap.getRol()).thenReturn(HesapRolu.MUSTERI);
        when(hesap.sepetBosMu()).thenReturn(false);
        when(hesap.getSepetKalemleri()).thenReturn(List.of(new SepetKalemi(kulaklik, 1)));
        when(hesap.getAd()).thenReturn("Mock Müşteri");
        when(hesap.getTelefon()).thenReturn("05551112233");
        sistem.sepettenSiparisOlustur(hesap, TestYardimcisi.ADRES);

        sistem.siparisReddet(new Gorevli("Görevli", "05000000003"), "S-101");

        ArgumentCaptor<Integer> tutar = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<String> aciklama = ArgumentCaptor.forClass(String.class);
        verify(hesap).paraYukle(tutar.capture(), aciklama.capture());
        assertEquals(864, tutar.getValue());
        assertEquals("S-101 iadesi", aciklama.getValue());
    }
}
