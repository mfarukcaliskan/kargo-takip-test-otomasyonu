package tk.kargo.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Senaryo 4: gorevli siparisi reddeder, tutar musteriye iade edilir. */
class GorevliRedIT extends TemelE2E {

    @Test
    @DisplayName("Reddedilen siparis: kargo olusmaz, bakiye 2036 -> 2500 iade edilir, bildirim gelir")
    void siparisReddiVeIade() {
        LoginPage login = login().ac();
        login.girisYap("taha", "fenerbahçe1907");
        MagazaPage magaza = new MagazaPage(driver, wait).hazirBekle();
        magaza.sepeteEkle("Termos");
        magaza.adresYaz(MagazaIT.ADRES).siparisVer();
        magaza.basariBekle("S-101 siparişi alındı.");
        magaza.bakiyeBekle("2036");
        login.cikisYap();

        login.girisYap("faruk", "weghkraldır");
        GorevliPage gorevli = new GorevliPage(driver, wait).hazirBekle();
        gorevli.siparisBekle("S-101");
        gorevli.reddet("S-101");
        assertThat(gorevli.bekleyenSayisi()).isZero();
        assertThat(driver.findElements(org.openqa.selenium.By.cssSelector("#gorevliKargolar li.gorevli-kargo")))
            .hasSize(2); // yalnizca hazir TK-1001 ve TK-1002; yeni kargo olusmadi
        login.cikisYap();

        login.girisYap("taha", "fenerbahçe1907");
        magaza.hazirBekle();
        magaza.bakiyeBekle("2500");
        magaza.siparisMetniBekle("Reddedildi");
        assertThat(magaza.siparisMetinleri().get(0)).contains("S-101").contains("Reddedildi");
        magaza.bildirimBekle("S-101 numaralı sipariş reddedildi. 464 TL iade edildi.");
        assertThat(driver.findElements(org.openqa.selenium.By.cssSelector("#kargoListesi li.kargo[data-takip='TK-1003']")))
            .isEmpty();
    }
}
