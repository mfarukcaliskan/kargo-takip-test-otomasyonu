package tk.kargo.e2e;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.extension.TestExecutionExceptionHandler;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.WebDriverWait;
import tk.kargo.HesapServisi;
import tk.kargo.KargoSistemi;
import tk.kargo.WebSunucu;

/**
 * Tum E2E testlerinin tabani: her test icin yeni sunucu (rastgele port) + yeni Chrome.
 * Gorunur mod icin E2E_HEADLESS=false (ortam degiskeni veya -DE2E_HEADLESS=false).
 * Implicit wait KULLANILMAZ; tum beklemeler WebDriverWait ile yapilir.
 */
abstract class TemelE2E {
    static final Duration BEKLEME = Duration.ofSeconds(10);

    protected WebDriver driver;
    protected WebDriverWait wait;
    protected WebSunucu sunucu;
    protected String anaUrl;

    /** Test hata verirse (AfterEach'ten ONCE) ekran goruntusu alir. */
    @RegisterExtension
    final TestExecutionExceptionHandler ekranGoruntusu = new TestExecutionExceptionHandler() {
        @Override
        public void handleTestExecutionException(ExtensionContext ctx, Throwable t) throws Throwable {
            ekranGoruntusuAl(ctx.getDisplayName());
            throw t;
        }
    };

    static boolean headless() {
        String deger = System.getProperty("E2E_HEADLESS", System.getenv("E2E_HEADLESS"));
        return deger == null || !deger.equalsIgnoreCase("false");
    }

    @BeforeEach
    void kur() throws IOException {
        sunucu = new WebSunucu(new KargoSistemi(), new HesapServisi());
        int port = sunucu.baslat(0);
        anaUrl = "http://127.0.0.1:" + port + "/";

        ChromeOptions secenek = new ChromeOptions();
        if (headless()) secenek.addArguments("--headless=new");
        secenek.addArguments("--window-size=1920,1080", "--no-sandbox", "--disable-dev-shm-usage",
            "--disable-gpu", "--remote-allow-origins=*");
        driver = new ChromeDriver(secenek);
        wait = new WebDriverWait(driver, BEKLEME);
    }

    @AfterEach
    void temizle() {
        if (driver != null) driver.quit();
        if (sunucu != null) sunucu.durdur();
    }

    LoginPage login() {
        return new LoginPage(driver, wait, anaUrl);
    }

    private void ekranGoruntusuAl(String ad) {
        if (driver == null) return;
        try {
            Path klasor = Path.of("target", "e2e-screenshots");
            Files.createDirectories(klasor);
            String zaman = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
            String dosya = (getClass().getSimpleName() + "-" + ad).replaceAll("[^A-Za-z0-9._-]", "_");
            byte[] png = ((TakesScreenshot) driver).getScreenshotAs(OutputType.BYTES);
            Files.write(klasor.resolve(dosya + "-" + zaman + ".png"), png);
        } catch (Exception e) {
            System.err.println("Ekran goruntusu alinamadi: " + e.getMessage());
        }
    }
}
