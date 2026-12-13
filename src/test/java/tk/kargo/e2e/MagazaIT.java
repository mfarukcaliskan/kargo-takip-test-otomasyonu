package tk.kargo.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;

/** Senaryo 2: magaza (arama, sepet, siparis). Termos 399 TL / 0.6 kg, Kulaklik 799 TL / 0.4 kg. */
class MagazaIT extends TemelE2E {
    static final String ADRES = "Malatya Battalgazi Atatürk Mahallesi Gül Sokak No 5";

    private MagazaPage magaza;

    @BeforeEach
    void musteriGirisi() {
        login().ac().girisYap("taha", "fenerbahçe1907");
        magaza = new MagazaPage(driver, wait).hazirBekle();
    }

    @Test
    @DisplayName("Urun arama: Termos tek sonuc, olmayan urun sifir sonuc, bos arama hepsi")
    void urunArama() {
        assertThat(magaza.urunMetinleri()).hasSize(3);

        magaza.ara("Termos", 1);
        assertThat(magaza.urunMetinleri().get(0)).contains("Termos").contains("399 TL");

        magaza.ara("termos", 1);
        magaza.ara("olmayanurun", 0);
        assertThat(driver.findElements(MagazaPage.URUNLER).size()).isZero();

        magaza.ara(" ", 3);
    }

    @Test
    @DisplayName("Sepete ekle: toplam = urun + kargo ucreti (399 + 65 = 464)")
    void sepeteEkleVeToplam() {
        magaza.ara("Termos", 1).sepeteEkle("Termos");

        magaza.sepetKalemSayisiBekle(1);
        magaza.sepetToplamiBekle("464");
        assertThat(magaza.sepetUrun()).isEqualTo("399");
        assertThat(magaza.sepetKargo()).isEqualTo("65");
        assertThat(driver.findElement(By.id("sepetListesi")).getText()).contains("Termos x1").contains("399 TL");
    }

    @Test
    @DisplayName("Iki urun: (399 + 799) urun + 1.0 kg icin 65 TL kargo = 1263; ayni urun tekrar eklenince adet artar")
    void cokluSepet() {
        magaza.sepeteEkle("Termos").sepeteEkle("Kulaklık");
        magaza.sepetKalemSayisiBekle(2);
        magaza.sepetToplamiBekle("1263");
        assertThat(magaza.sepetUrun()).isEqualTo("1198");
        assertThat(magaza.sepetKargo()).isEqualTo("65");

        // Termos x2 -> 1.6 kg => ceil(1.6)=2 => 50 + 30 = 80 TL kargo; urun 399*2 + 799 = 1597
        magaza.sepeteEkle("Termos");
        magaza.sepetToplamiBekle("1677");
        assertThat(magaza.sepetKargo()).isEqualTo("80");
        assertThat(driver.findElement(By.id("sepetListesi")).getText()).contains("Termos x2");
    }

    @Test
    @DisplayName("Sepetten cikar: kalem silinir, toplam sifirlanir")
    void sepettenCikar() {
        magaza.sepeteEkle("Termos");
        magaza.sepetToplamiBekle("464");

        magaza.sepettenCikar("Termos");

        magaza.sepetKalemSayisiBekle(0);
        magaza.sepetToplamiBekle("0");
        assertThat(driver.findElements(By.cssSelector("#sepetListesi li")).size()).isZero();
        assertThat(magaza.sepetUrun()).isEqualTo("0");
    }

    @Test
    @DisplayName("Bos sepetle siparis: 'Sepetiniz bos' hatasi, bakiye degismez")
    void bosSepetSiparis() {
        magaza.adresYaz(ADRES).siparisVer();

        magaza.hataBekle("Sepetiniz boş.");
        assertThat(magaza.bakiye()).isEqualTo("2500");
        assertThat(driver.findElements(MagazaPage.SIPARISLER).size()).isZero();
    }

    @Test
    @DisplayName("Gecersiz kisa adres: hata verir, siparis olusmaz, sepet ve bakiye korunur")
    void kisaAdres() {
        magaza.sepeteEkle("Termos");
        magaza.adresYaz("Malatya").siparisVer();

        magaza.hataBekle("Adres en az 20 harf içermeli.");
        assertThat(magaza.bakiye()).isEqualTo("2500");
        assertThat(magaza.sepetKalemSayisi()).isEqualTo(1);
        assertThat(driver.findElements(MagazaPage.SIPARISLER).size()).isZero();
    }

    @Test
    @DisplayName("Basarili siparis: numara gosterilir, sepet bosalir, bakiye 2500 -> 2036 duser")
    void basariliSiparis() {
        magaza.sepeteEkle("Termos");
        magaza.sepetToplamiBekle("464");

        magaza.adresYaz(ADRES).siparisVer();

        magaza.basariBekle("S-101 siparişi alındı. Toplam 464 TL.");
        magaza.bakiyeBekle("2036");
        magaza.sepetKalemSayisiBekle(0);
        magaza.siparisMetniBekle("S-101");
        assertThat(magaza.siparisMetinleri()).hasSize(1);
        assertThat(magaza.siparisMetinleri().get(0)).contains("S-101").contains("464 TL").contains("Onay bekliyor");
        magaza.bildirimBekle("S-101 siparişiniz alındı");
    }
}
