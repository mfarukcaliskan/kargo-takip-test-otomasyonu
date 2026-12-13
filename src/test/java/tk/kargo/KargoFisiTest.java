package tk.kargo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@DisplayName("KargoFisi")
class KargoFisiTest {
    static {
        TestYardimcisi.rota();   // Byte Buddy deneysel modunu (JDK 25) mock olusmadan once ayarlar
    }

    private final KargoFisi fis = new KargoFisi();

    @Nested
    @DisplayName("Gercek Kargo nesnesiyle")
    class GercekKargo {
        private Kargo kargo;

        @BeforeEach
        void hazirla() {
            kargo = TestYardimcisi.kargo(2.5);
        }

        @Test
        void temelAlanlarFistedir() {
            String metin = fis.olustur(kargo, "Taha (sipariş cüzdanı)");
            assertThat(metin)
                .contains("TK KARGO FİŞİ")
                .contains("Takip numarası : TK-1")
                .contains("Gönderici      : Ali Veli")
                .contains("Alıcı          : Ayşe Yılmaz")
                .contains("Teslim noktası : Malatya Merkez Atatürk Caddesi")
                .contains("İçerik         : Kitap")
                .contains("Ağırlık        : 2.5 kg")
                .contains("Kargo ücreti   : 95 TL")
                .contains("Ödeme          : Taha (sipariş cüzdanı)")
                .contains("Güncel durum   : Hazırlanıyor")
                .contains("Teslimat türü  : Adrese teslim")
                .contains("HAREKETLER")
                .contains("Kargo kaydı oluşturuldu.");
        }

        @Test
        void teslimEdilmemisKargodaTeslimBilgisiVeSubeSatiriYoktur() {
            String metin = fis.olustur(kargo, "x");
            assertThat(metin).doesNotContain("Teslim alan").doesNotContain("Teslim zamanı")
                .doesNotContain("Deneme sayısı").doesNotContain("Şube bekleme");
        }

        @Test
        void subeTercihindeTeslimNoktasiSubeOlurVeBeklemeSatiriGelir() {
            kargo.teslimatTercihiDegistir(TeslimatTercihi.SUBEDEN, "x");
            TestYardimcisi.ilerlet(kargo, 3);
            String metin = fis.olustur(kargo, "x");
            assertThat(metin)
                .contains("Teslim noktası : Malatya teslim şubesi")
                .doesNotContain("Teslim noktası : Malatya Merkez")
                .contains("Teslimat türü  : Şubeden alacağım")
                .contains("Güncel durum   : Şubede bekliyor")
                .contains("Şube bekleme   : 3 gün kaldı");
        }

        @Test
        void teslimEdilincedeTeslimAlanZamanVeDenemeSayisiGelir() {
            TestYardimcisi.ilerlet(kargo, 4);
            String metin = fis.olustur(kargo, "x");
            assertThat(metin).contains("Teslim alan    : Ayşe Yılmaz")
                .contains("Teslim zamanı  : ").contains("Deneme sayısı  : 1")
                .contains("Tahmini teslim : Teslim edildi");
        }

        @Test
        void basarisizDenemeSonrasiDenemeSayisiIkiOlur() {
            TestYardimcisi.ilerlet(kargo, 3);
            kargo.teslimEdilemedi("Alıcı evde yok", "x");
            kargo.yenidenDagitimaCikar("x");
            kargo.ilerlet(TestYardimcisi.rota(), kargo.getTeslimKodu());
            String metin = fis.olustur(kargo, "x");
            assertThat(metin).contains("Deneme sayısı  : 2")
                .contains("Teslim edilemedi: Alıcı evde yok")
                .contains("Yeniden dağıtıma çıkarıldı.");
        }

        @Test
        void hareketlerZamanSirasiylaListelenir() {
            TestYardimcisi.ilerlet(kargo, 2);
            String metin = fis.olustur(kargo, "x");
            int kayit = metin.indexOf("Kayıt noktası");
            int kabul = metin.indexOf("Kargo kabul");
            int aktarma = metin.indexOf("Malatya aktarma");
            assertTrue(kayit > 0 && kayit < kabul && kabul < aktarma);
        }
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("Sahte (mock) Kargo ile")
    class SahteKargo {
        @Mock
        private Kargo kargo;

        @Test
        void fisSadeceGerekliGetterlariOkurTeslimBilgisiniOkumaz() {
            when(kargo.getTakipNumarasi()).thenReturn("TK-77");
            when(kargo.getHareketler()).thenReturn(List.of(new KargoHareketi(KargoDurumu.HAZIRLANIYOR, "Kayıt noktası", "Kargo kaydı oluşturuldu.")));
            when(kargo.getGonderici()).thenReturn(new Gonderici("Mock Gönderici", "05551112233"));
            when(kargo.getAlici()).thenReturn(new Alici("Mock Alıcı", "05554445566", "Mock Adres"));
            when(kargo.getTeslimatTercihi()).thenReturn(TeslimatTercihi.ADRESE);
            when(kargo.getIcerik()).thenReturn("Mock içerik");
            when(kargo.getAgirlikKg()).thenReturn(1.0);
            when(kargo.getUcret()).thenReturn(65);
            when(kargo.getGorunenDurum()).thenReturn("Hazırlanıyor");
            when(kargo.getTahminiTeslimat()).thenReturn("yarın");
            when(kargo.getSubeBeklemeBilgisi()).thenReturn("");

            String metin = fis.olustur(kargo, "Mock ödeme");

            assertThat(metin).contains("TK-77").contains("Mock Gönderici").contains("Mock Adres")
                .contains("Tahmini teslim : yarın").contains("Ödeme          : Mock ödeme");
            verify(kargo, never()).getTeslimZamani();
            verify(kargo, never()).getTeslimatDenemesi();
        }
    }

    @Nested
    @DisplayName("kaydet: takip numarasi dogrulamasi")
    class Kaydet {
        @ParameterizedTest(name = "\"{0}\" dosya adi olarak kabul edilmez")
        @NullAndEmptySource
        @ValueSource(strings = {"abc", "TK-", "TK-12a", "tk-1001", "../TK-1", "TK-1/../x", "TK-1\n", "TK-1.txt", " TK-1"})
        void gecersizTakipNumarasiDosyaYazmadanReddedilir(String numara) {
            IllegalArgumentException hata = assertThrows(IllegalArgumentException.class, () -> fis.kaydet(numara, "metin"));
            assertEquals("Geçerli takip numarası gerekli.", hata.getMessage());
        }
    }
}
