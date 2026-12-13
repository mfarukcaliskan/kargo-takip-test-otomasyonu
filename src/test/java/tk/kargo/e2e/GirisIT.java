package tk.kargo.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openqa.selenium.By;
import org.openqa.selenium.support.ui.ExpectedConditions;

/** Senaryo 1: giris, hata mesajlari, bos alanlar, cikis. */
class GirisIT extends TemelE2E {

    @Test
    @DisplayName("Musteri girisi: magaza bolumu ve bakiye gorunur, gorevli bolumu gizli")
    void musteriGirisi() {
        LoginPage login = login().ac();
        login.girisYap("taha", "fenerbahçe1907");

        login.basariBekle("Giriş başarılı.");
        MagazaPage magaza = new MagazaPage(driver, wait).hazirBekle();
        assertThat(login.kullaniciBilgisi()).isEqualTo("Taha Göktuğ Karaca (MUSTERI)");
        magaza.bakiyeBekle("2500");
        assertThat(login.gorunuyor(LoginPage.MUSTERI_BOLUMU)).isTrue();
        assertThat(login.gorunuyor(LoginPage.GOREVLI_BOLUMU)).isFalse();
        assertThat(login.gorunuyor(LoginPage.GIRIS_BOLUMU)).isFalse();
    }

    @Test
    @DisplayName("Gorevli girisi: gorevli bolumu gorunur, musteri bolumu gizli")
    void gorevliGirisi() {
        LoginPage login = login().ac();
        login.girisYap("faruk", "weghkraldır");

        new GorevliPage(driver, wait).hazirBekle();
        assertThat(login.kullaniciBilgisi()).isEqualTo("Muhammed Faruk Çalışkan (GOREVLI)");
        assertThat(login.gorunuyor(LoginPage.GOREVLI_BOLUMU)).isTrue();
        assertThat(login.gorunuyor(LoginPage.MUSTERI_BOLUMU)).isFalse();
    }

    @Test
    @DisplayName("Yonetici girisi: gorevli bolumu gorunur, musteri bolumu gizli")
    void yoneticiGirisi() {
        LoginPage login = login().ac();
        login.girisYap("admin", "admin123");

        new GorevliPage(driver, wait).hazirBekle();
        assertThat(login.kullaniciBilgisi()).isEqualTo("TK Yönetici (YONETICI)");
        assertThat(login.gorunuyor(LoginPage.MUSTERI_BOLUMU)).isFalse();
    }

    @ParameterizedTest(name = "[{index}] kullanici=''{0}'' parola=''{1}''")
    @CsvSource(value = {
        "taha,yanlisparola",
        "taha,FENERBAHÇE1907",
        "admin,admin12",
        "faruk,admin123",
        "olmayankisi,herhangi",
        "'   ',fenerbahçe1907",
        "taha,''",
        "'',''"
    })
    @DisplayName("Yanlis veya eksik giris bilgisi hata mesaji gosterir")
    void yanlisGiris(String kullanici, String parola) {
        LoginPage login = login().ac();
        login.girisDene(kullanici, parola);

        login.hataBekle("Kullanıcı adı veya parola hatalı.");
        assertThat(login.gorunuyor(LoginPage.GIRIS_BTN)).isTrue();
        assertThat(driver.findElements(LoginPage.CIKIS_BTN).get(0).isDisplayed()).isFalse();
        assertThat(login.gorunuyor(LoginPage.MUSTERI_BOLUMU)).isFalse();
        assertThat(login.gorunuyor(LoginPage.GOREVLI_BOLUMU)).isFalse();
    }

    @Test
    @DisplayName("Bos alanlarla giris denemesi hata verir ve oturum acilmaz")
    void bosAlanlar() {
        LoginPage login = login().ac();
        wait.until(ExpectedConditions.elementToBeClickable(LoginPage.GIRIS_BTN)).click();

        login.hataBekle("hatalı");
        assertThat(driver.findElement(LoginPage.KULLANICI).getAttribute("value")).isEmpty();
        assertThat(driver.findElement(LoginPage.PAROLA).getAttribute("value")).isEmpty();
        assertThat(login.kullaniciBilgisi()).isEmpty();
    }

    @Test
    @DisplayName("Cikis: giris formu geri gelir, rol bolumleri gizlenir")
    void cikis() {
        LoginPage login = login().ac();
        login.girisYap("taha", "fenerbahçe1907");
        new MagazaPage(driver, wait).hazirBekle();

        login.cikisYap();

        login.basariBekle("Çıkış yapıldı.");
        assertThat(login.gorunuyor(LoginPage.GIRIS_BOLUMU)).isTrue();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(LoginPage.MUSTERI_BOLUMU));
        assertThat(login.kullaniciBilgisi()).isEmpty();
        assertThat(driver.findElements(By.cssSelector("#cikisBtn:not([hidden])"))).isEmpty();
    }

    @Test
    @DisplayName("Cikistan sonra sayfa yenilenince oturum kapali kalir (cerez silinmis)")
    void cikistanSonraYenileme() {
        LoginPage login = login().ac();
        login.girisYap("taha", "fenerbahçe1907");
        new MagazaPage(driver, wait).hazirBekle();
        login.cikisYap();

        driver.navigate().refresh();

        wait.until(ExpectedConditions.visibilityOfElementLocated(LoginPage.GIRIS_BTN));
        assertThat(login.gorunuyor(LoginPage.MUSTERI_BOLUMU)).isFalse();
    }
}
