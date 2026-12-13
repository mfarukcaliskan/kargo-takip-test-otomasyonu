package tk.kargo.e2e;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/** Musteri bolumu: urun arama, sepet, siparis, kargo ve bildirim listeleri. */
class MagazaPage extends SayfaTaban {
    static final By ARA = By.id("ara");
    static final By ARA_BTN = By.id("araBtn");
    static final By URUNLER = By.cssSelector("#urunListesi li.urun");
    static final By SEPET_KALEMLERI = By.cssSelector("#sepetListesi li");
    static final By SEPET_URUN = By.id("sepetUrun");
    static final By SEPET_KARGO = By.id("sepetKargo");
    static final By SEPET_TOPLAM = By.id("sepetToplam");
    static final By ADRES = By.id("siparisAdres");
    static final By SIPARIS_BTN = By.id("siparisVerBtn");
    static final By SIPARISLER = By.cssSelector("#siparisListesi li.siparis");
    static final By BAKIYE = By.id("bakiye");

    MagazaPage(WebDriver driver, WebDriverWait wait) {
        super(driver, wait);
    }

    /** Musteri bolumu acilir ve ilk yukleme (urun listesi + sepet) tamamlanir. */
    MagazaPage hazirBekle() {
        wait.until(ExpectedConditions.visibilityOfElementLocated(LoginPage.MUSTERI_BOLUMU));
        wait.until(ExpectedConditions.numberOfElementsToBeMoreThan(URUNLER, 0));
        return this;
    }

    MagazaPage ara(String metin, int beklenenSayi) {
        yaz(ARA, metin);
        tikla(ARA_BTN);
        wait.until(ExpectedConditions.numberOfElementsToBe(URUNLER, beklenenSayi));
        return this;
    }

    List<String> urunMetinleri() {
        return driver.findElements(URUNLER).stream().map(WebElement::getText).toList();
    }

    MagazaPage sepeteEkle(String urunAdi) {
        tikla(By.xpath("//li[contains(@class,'urun')][contains(.,'" + urunAdi
            + "')]//button[contains(@class,'sepete-ekle')]"));
        basariBekle(urunAdi + " sepete eklendi.");
        return this;
    }

    MagazaPage sepettenCikar(String urunAdi) {
        tikla(By.xpath("//li[contains(@class,'sepet-kalemi')][contains(.,'" + urunAdi
            + "')]//button[contains(@class,'sepetten-cikar')]"));
        return this;
    }

    void sepetKalemSayisiBekle(int sayi) {
        wait.until(ExpectedConditions.numberOfElementsToBe(SEPET_KALEMLERI, sayi));
    }

    int sepetKalemSayisi() {
        return driver.findElements(SEPET_KALEMLERI).size();
    }

    String sepetUrun() { return driver.findElement(SEPET_URUN).getText(); }
    String sepetKargo() { return driver.findElement(SEPET_KARGO).getText(); }
    String sepetToplam() { return driver.findElement(SEPET_TOPLAM).getText(); }
    String bakiye() { return driver.findElement(BAKIYE).getText(); }

    void sepetToplamiBekle(String toplam) {
        wait.until(ExpectedConditions.textToBe(SEPET_TOPLAM, toplam));
    }

    void bakiyeBekle(String tutar) {
        wait.until(ExpectedConditions.textToBe(BAKIYE, tutar));
    }

    MagazaPage adresYaz(String adres) {
        yaz(ADRES, adres);
        return this;
    }

    MagazaPage siparisVer() {
        tikla(SIPARIS_BTN);
        return this;
    }

    List<String> siparisMetinleri() {
        return driver.findElements(SIPARISLER).stream().map(WebElement::getText).toList();
    }

    void siparisMetniBekle(String parca) {
        wait.until(ExpectedConditions.textToBePresentInElementLocated(By.id("siparisListesi"), parca));
    }

    /** Kargolarim listesinde ilgili kargonun satirini bekler ve metnini dondurur. */
    String kargoSatiri(String takipNo) {
        By konum = By.cssSelector("#kargoListesi li.kargo[data-takip='" + takipNo + "']");
        return wait.until(ExpectedConditions.visibilityOfElementLocated(konum)).getText();
    }

    /** "TK-1001 · Transferde · kod: 123456" satirindan 6 haneli takip kodunu okur. */
    String takipKodu(String takipNo) {
        Matcher m = Pattern.compile("kod: (\\d{6})").matcher(kargoSatiri(takipNo));
        if (!m.find()) throw new AssertionError("Takip kodu satirda bulunamadi");
        return m.group(1);
    }

    /** Bildirimlerden "Teslimat kodunuz: 1234" degerini okur. */
    String teslimKodu() {
        wait.until(ExpectedConditions.textToBePresentInElementLocated(By.id("bildirimListesi"), "Teslimat kodunuz"));
        String metin = driver.findElement(By.id("bildirimListesi")).getText();
        Matcher m = Pattern.compile("Teslimat kodunuz: (\\d{4})").matcher(metin);
        if (!m.find()) throw new AssertionError("Teslim kodu bildirimde bulunamadi: " + metin);
        return m.group(1);
    }

    void bildirimBekle(String parca) {
        wait.until(ExpectedConditions.textToBePresentInElementLocated(By.id("bildirimListesi"), parca));
    }

    String bildirimler() {
        return driver.findElement(By.id("bildirimListesi")).getText();
    }
}
