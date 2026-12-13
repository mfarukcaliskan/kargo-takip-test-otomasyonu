package tk.kargo.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.support.ui.ExpectedConditions;

/** Senaryo 6: rol bazli gorunurluk ve yetki. */
class YetkiIT extends TemelE2E {

    @Test
    @DisplayName("Giris yapilmadan musteri ve gorevli bolumleri gizli; yalniz giris ve takip gorunur")
    void girissizGorunurluk() {
        LoginPage login = login().ac();

        assertThat(login.gorunuyor(LoginPage.GIRIS_BOLUMU)).isTrue();
        assertThat(login.gorunuyor(LoginPage.TAKIP_BOLUMU)).isTrue();
        assertThat(login.gorunuyor(LoginPage.MUSTERI_BOLUMU)).isFalse();
        assertThat(login.gorunuyor(LoginPage.GOREVLI_BOLUMU)).isFalse();
        assertThat(login.gorunuyor(LoginPage.CIKIS_BTN)).isFalse();
        assertThat(driver.findElements(By.cssSelector("#urunListesi li")).size()).isZero();
        assertThat(driver.findElements(By.cssSelector("#bekleyenSiparisler li")).size()).isZero();
    }

    @Test
    @DisplayName("Musteri girisinde gorevli bolumu ve kabul/ilerlet dugmeleri gorunmez")
    void musteriGorevliBolumunuGoremez() {
        LoginPage login = login().ac();
        login.girisYap("taha", "fenerbahçe1907");
        new MagazaPage(driver, wait).hazirBekle();

        assertThat(login.gorunuyor(LoginPage.GOREVLI_BOLUMU)).isFalse();
        assertThat(driver.findElements(By.cssSelector(".kabul-btn, .red-btn, .ilerlet-btn")).stream()
            .anyMatch(e -> e.isDisplayed())).isFalse();
        assertThat(driver.findElements(By.cssSelector("#gorevliKargolar li")).size()).isZero();
    }

    @Test
    @DisplayName("Gorevli girisinde musteri bolumu (sepet, bakiye) gorunmez")
    void gorevliMusteriBolumunuGoremez() {
        LoginPage login = login().ac();
        login.girisYap("faruk", "weghkraldır");
        new GorevliPage(driver, wait).hazirBekle();

        assertThat(login.gorunuyor(LoginPage.MUSTERI_BOLUMU)).isFalse();
        assertThat(login.gorunuyor(MagazaPage.SIPARIS_BTN)).isFalse();
        assertThat(login.gorunuyor(MagazaPage.BAKIYE)).isFalse();
    }

    @Test
    @DisplayName("Cikistan sonra onceki rolun bolumu geri gelmez; baska rolle girilince yalniz o rolun bolumu acilir")
    void rolDegisimi() {
        LoginPage login = login().ac();
        login.girisYap("taha", "fenerbahçe1907");
        new MagazaPage(driver, wait).hazirBekle();
        login.cikisYap();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(LoginPage.MUSTERI_BOLUMU));

        login.girisYap("faruk", "weghkraldır");
        new GorevliPage(driver, wait).hazirBekle();

        assertThat(login.gorunuyor(LoginPage.MUSTERI_BOLUMU)).isFalse();
        assertThat(login.kullaniciBilgisi()).contains("GOREVLI").doesNotContain("MUSTERI");
    }

    @Test
    @DisplayName("Oturumsuz API cagrilari 401 doner (tarayici icinden fetch)")
    void oturumsuzApi() {
        login().ac();
        Object kod = ((JavascriptExecutor) driver).executeAsyncScript(
            "const bitti = arguments[arguments.length - 1];"
            + "Promise.all(['/api/sepet', '/api/gorevli/siparisler', '/api/kargolarim']"
            + ".map(y => fetch(y).then(r => r.status))).then(bitti);");
        assertThat(kod).asList().containsExactly(401L, 401L, 401L);
    }

    @Test
    @DisplayName("Musteri oturumuyla gorevli API'si 403 doner")
    void musteriGorevliApiYetkisiz() {
        LoginPage login = login().ac();
        login.girisYap("taha", "fenerbahçe1907");
        new MagazaPage(driver, wait).hazirBekle();
        Object durum = ((JavascriptExecutor) driver).executeAsyncScript(
            "const bitti = arguments[arguments.length - 1];"
            + "fetch('/api/gorevli/kargolar').then(r => r.status).then(bitti);");
        assertThat(durum).isEqualTo(403L);
    }
}
