package tk.kargo.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Senaryo 5: girissiz takip (TK-1001 hazir kargosu). */
class GirissizTakipIT extends TemelE2E {
    static final String HATA = "Takip bağlantısı veya doğrulama kodu hatalı.";

    /** TK-1001'in rastgele kodunu taha'nin Kargolarim listesinden okur, sonra cikis yapar. */
    private String tk1001Kodu() {
        LoginPage login = login().ac();
        login.girisYap("taha", "fenerbahçe1907");
        String kod = new MagazaPage(driver, wait).hazirBekle().takipKodu("TK-1001");
        login.cikisYap();
        return kod;
    }

    @Test
    @DisplayName("Takip formu giris yapmadan gorunur; sonuc alani baslangicta gizli")
    void formGirissizGorunur() {
        LoginPage login = login().ac();
        assertThat(login.gorunuyor(LoginPage.TAKIP_BOLUMU)).isTrue();
        assertThat(new TakipPage(driver, wait).sonucGorunuyor()).isFalse();
        assertThat(driver.findElements(TakipPage.HAREKETLER).size()).isZero();
    }

    @Test
    @DisplayName("Yanlis dogrulama kodu: hata mesaji, sonuc gizli")
    void yanlisKod() {
        String dogru = tk1001Kodu();
        String yanlis = dogru.equals("123456") ? "654321" : "123456";
        TakipPage takip = new TakipPage(driver, wait);

        takip.sorgula("TK-1001", yanlis);

        takip.hataBekle(HATA);
        assertThat(takip.sonucGorunuyor()).isFalse();
        assertThat(driver.findElements(TakipPage.HAREKETLER).size()).isZero();
    }

    @Test
    @DisplayName("Dogru kodla TK-1001 hareket listesi ve maskeli bilgiler gorunur")
    void dogruKod() {
        String kod = tk1001Kodu();
        TakipPage takip = new TakipPage(driver, wait);

        takip.sorgula("takip/TK-1001", kod);

        takip.basariBekle("Takip bilgisi bulundu.");
        takip.sonucBekle();
        assertThat(takip.durum()).isEqualTo("TK-1001 — Transferde");
        assertThat(takip.hareketler()).hasSize(3);
        assertThat(takip.hareketler().get(0)).contains("Hazırlanıyor").contains("Kargo kaydı oluşturuldu.");
        assertThat(takip.hareketler().get(1)).contains("Kabul edildi");
        assertThat(takip.hareketler().get(2)).contains("Transferde");
        assertThat(takip.alici()).isEqualTo("Ta** Gö**** Ka****");
        assertThat(takip.telefon()).isEqualTo("05*********");
    }

    @Test
    @DisplayName("Basarili sorgudan sonra yanlis kod: onceki sonuc gizlenir")
    void onceSonucSonraHata() {
        String kod = tk1001Kodu();
        TakipPage takip = new TakipPage(driver, wait);
        takip.sorgula("TK-1001", kod);
        takip.sonucBekle();

        takip.sorgula("TK-1001", "000000");

        takip.hataBekle(HATA);
        wait.until(org.openqa.selenium.support.ui.ExpectedConditions.invisibilityOfElementLocated(TakipPage.SONUC));
    }

    @ParameterizedTest(name = "[{index}] no=''{0}'' kod=''{1}''")
    @CsvSource(value = {
        "abc,123456",
        "TK-,123456",
        "TK-9999,123456",
        "1001,123456",
        "TK-1001-1,123456",
        "TK-1002,abcdef",
        "TK-1002,''"
    })
    @DisplayName("Gecersiz format / bilinmeyen numara: hata mesaji, sonuc gizli")
    void gecersizFormat(String no, String kod) {
        TakipPage takip = new TakipPage(driver, wait);
        login().ac();

        takip.sorgula(no, kod);

        takip.hataBekle(HATA);
        assertThat(takip.sonucGorunuyor()).isFalse();
    }

    @Test
    @DisplayName("Bos takip numarasi: anlasilir hata mesaji")
    void bosNumara() {
        TakipPage takip = new TakipPage(driver, wait);
        login().ac();

        takip.sorgula("", "123456");

        takip.hataBekle("Takip numarasını girin");
        assertThat(takip.sonucGorunuyor()).isFalse();
    }
}
