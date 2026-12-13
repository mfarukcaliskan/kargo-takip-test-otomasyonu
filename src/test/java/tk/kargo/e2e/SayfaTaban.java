package tk.kargo.e2e;

import java.util.List;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/** Page Object'lerin ortak parcasi: mesaj seridi ve gorunurluk yardimcilari. */
abstract class SayfaTaban {
    protected final WebDriver driver;
    protected final WebDriverWait wait;

    static final By MESAJ = By.id("mesaj");

    SayfaTaban(WebDriver driver, WebDriverWait wait) {
        this.driver = driver;
        this.wait = wait;
    }

    public String mesaj() {
        return driver.findElement(MESAJ).getText();
    }

    /** Mesaj seridinde metin gorunene kadar bekler. */
    public void mesajBekle(String parca) {
        wait.until(ExpectedConditions.textToBePresentInElementLocated(MESAJ, parca));
    }

    public void hataBekle(String parca) {
        mesajBekle(parca);
        wait.until(ExpectedConditions.attributeContains(MESAJ, "class", "hata"));
    }

    public void basariBekle(String parca) {
        mesajBekle(parca);
        wait.until(ExpectedConditions.attributeContains(MESAJ, "class", "basari"));
    }

    protected void yaz(By konum, String metin) {
        WebElement e = wait.until(ExpectedConditions.visibilityOfElementLocated(konum));
        e.clear();
        e.sendKeys(metin);
    }

    protected void tikla(By konum) {
        wait.until(ExpectedConditions.elementToBeClickable(konum)).click();
    }

    public boolean gorunuyor(By konum) {
        List<WebElement> l = driver.findElements(konum);
        return !l.isEmpty() && l.get(0).isDisplayed();
    }

    public void gizliOlmasiniBekle(By konum) {
        wait.until(ExpectedConditions.invisibilityOfElementLocated(konum));
    }

    public void gorunmesiniBekle(By konum) {
        wait.until(ExpectedConditions.visibilityOfElementLocated(konum));
    }
}
