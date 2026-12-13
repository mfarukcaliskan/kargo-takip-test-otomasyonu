package tk.kargo.e2e;

import java.util.List;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/** Girissiz kargo takip formu ve sonuc alani. */
class TakipPage extends SayfaTaban {
    static final By NO = By.id("takipNo");
    static final By KOD = By.id("takipKod");
    static final By BTN = By.id("takipBtn");
    static final By SONUC = By.id("takipSonuc");
    static final By DURUM = By.id("takipDurum");
    static final By HAREKETLER = By.cssSelector("#hareketListesi li.hareket");

    TakipPage(WebDriver driver, WebDriverWait wait) {
        super(driver, wait);
    }

    TakipPage sorgula(String no, String kod) {
        yaz(NO, no);
        yaz(KOD, kod);
        tikla(BTN);
        return this;
    }

    void sonucBekle() {
        wait.until(ExpectedConditions.visibilityOfElementLocated(SONUC));
    }

    boolean sonucGorunuyor() {
        return gorunuyor(SONUC);
    }

    void durumBekle(String parca) {
        wait.until(ExpectedConditions.textToBePresentInElementLocated(DURUM, parca));
    }

    String durum() { return driver.findElement(DURUM).getText(); }
    String gonderici() { return driver.findElement(By.id("takipGonderici")).getText(); }
    String alici() { return driver.findElement(By.id("takipAlici")).getText(); }
    String telefon() { return driver.findElement(By.id("takipTelefon")).getText(); }

    List<String> hareketler() {
        return driver.findElements(HAREKETLER).stream().map(WebElement::getText).toList();
    }
}
