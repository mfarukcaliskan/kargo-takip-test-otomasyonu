package tk.kargo.e2e;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/** Gorevli bolumu: bekleyen siparisler ve kargo ilerletme. */
class GorevliPage extends SayfaTaban {
    GorevliPage(WebDriver driver, WebDriverWait wait) {
        super(driver, wait);
    }

    /** Bolum acilir; hazir kargolar (TK-1001) yuklenince liste hazir demektir. */
    GorevliPage hazirBekle() {
        wait.until(ExpectedConditions.visibilityOfElementLocated(LoginPage.GOREVLI_BOLUMU));
        wait.until(ExpectedConditions.visibilityOfElementLocated(kargo("TK-1001")));
        return this;
    }

    private static By siparis(String no) {
        return By.cssSelector("#bekleyenSiparisler li.bekleyen-siparis[data-numara='" + no + "']");
    }

    private static By kargo(String takipNo) {
        return By.cssSelector("#gorevliKargolar li.gorevli-kargo[data-takip='" + takipNo + "']");
    }

    private static By durum(String takipNo) {
        return By.cssSelector("#gorevliKargolar li[data-takip='" + takipNo + "'] .kargo-durum");
    }

    private static By alt(String takipNo, String sinif) {
        return By.cssSelector("#gorevliKargolar li[data-takip='" + takipNo + "'] " + sinif);
    }

    void siparisBekle(String no) {
        wait.until(ExpectedConditions.visibilityOfElementLocated(siparis(no)));
    }

    int bekleyenSayisi() {
        return driver.findElements(By.cssSelector("#bekleyenSiparisler li.bekleyen-siparis")).size();
    }

    String siparisMetni(String no) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(siparis(no))).getText();
    }

    GorevliPage kabulEt(String no) {
        tikla(By.cssSelector("#bekleyenSiparisler li[data-numara='" + no + "'] .kabul-btn"));
        basariBekle(no + " kabul edildi.");
        wait.until(ExpectedConditions.invisibilityOfElementLocated(siparis(no)));
        return this;
    }

    GorevliPage reddet(String no) {
        tikla(By.cssSelector("#bekleyenSiparisler li[data-numara='" + no + "'] .red-btn"));
        basariBekle(no + " reddedildi.");
        wait.until(ExpectedConditions.invisibilityOfElementLocated(siparis(no)));
        return this;
    }

    void kargoBekle(String takipNo) {
        wait.until(ExpectedConditions.visibilityOfElementLocated(kargo(takipNo)));
    }

    String kargoDurumu(String takipNo) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(durum(takipNo))).getText();
    }

    void durumBekle(String takipNo, String beklenen) {
        wait.until(ExpectedConditions.textToBe(durum(takipNo), beklenen));
    }

    /** Teslim oncesi asamalar: Ilerlet'e basar ve yeni durumu bekler. */
    GorevliPage ilerlet(String takipNo, String beklenenDurum) {
        tikla(alt(takipNo, ".ilerlet-btn"));
        durumBekle(takipNo, beklenenDurum);
        return this;
    }

    /** Kod ve teslim alan alanlarini doldurup Ilerlet'e basar (sonucu beklemez). */
    GorevliPage ilerletDene(String takipNo, String teslimKodu, String teslimAlan) {
        WebElement kod = wait.until(ExpectedConditions.visibilityOfElementLocated(alt(takipNo, ".teslim-kodu")));
        kod.clear();
        kod.sendKeys(teslimKodu);
        WebElement alan = driver.findElement(alt(takipNo, ".teslim-alan"));
        alan.clear();
        alan.sendKeys(teslimAlan);
        tikla(alt(takipNo, ".ilerlet-btn"));
        return this;
    }

    int ilerletDugmeSayisi(String takipNo) {
        return driver.findElements(alt(takipNo, ".ilerlet-btn")).size();
    }
}
