package tk.kargo.e2e;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/** Giris formu, oturum alani ve rol bolumlerinin gorunurlugu. */
class LoginPage extends SayfaTaban {
    static final By KULLANICI = By.id("kullaniciAdi");
    static final By PAROLA = By.id("parola");
    static final By GIRIS_BTN = By.id("girisBtn");
    static final By CIKIS_BTN = By.id("cikisBtn");
    static final By GIRIS_BOLUMU = By.id("girisBolumu");
    static final By MUSTERI_BOLUMU = By.id("musteriBolumu");
    static final By GOREVLI_BOLUMU = By.id("gorevliBolumu");
    static final By TAKIP_BOLUMU = By.id("takipBolumu");
    static final By KULLANICI_BILGI = By.id("kullaniciBilgi");

    private final String url;

    LoginPage(WebDriver driver, WebDriverWait wait, String url) {
        super(driver, wait);
        this.url = url;
    }

    LoginPage ac() {
        driver.get(url);
        wait.until(ExpectedConditions.visibilityOfElementLocated(GIRIS_BTN));
        return this;
    }

    LoginPage girisDene(String kullanici, String parola) {
        yaz(KULLANICI, kullanici);
        yaz(PAROLA, parola);
        tikla(GIRIS_BTN);
        return this;
    }

    /** Basarili giris: cikis butonu gorunene kadar bekler. */
    LoginPage girisYap(String kullanici, String parola) {
        girisDene(kullanici, parola);
        wait.until(ExpectedConditions.visibilityOfElementLocated(CIKIS_BTN));
        return this;
    }

    LoginPage cikisYap() {
        tikla(CIKIS_BTN);
        wait.until(ExpectedConditions.visibilityOfElementLocated(GIRIS_BTN));
        wait.until(ExpectedConditions.invisibilityOfElementLocated(CIKIS_BTN));
        return this;
    }

    String kullaniciBilgisi() {
        return driver.findElement(KULLANICI_BILGI).getText();
    }
}
