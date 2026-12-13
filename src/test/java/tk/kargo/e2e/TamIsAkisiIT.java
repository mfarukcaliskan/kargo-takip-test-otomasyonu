package tk.kargo.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Senaryo 3 (altin yol): siparis -> gorevli kabul -> takip no/kodu -> girissiz takip (maskeli)
 * -> ilerletme -> yanlis/dogru teslim kodu -> "Teslim edildi".
 */
class TamIsAkisiIT extends TemelE2E {

    @Test
    @DisplayName("Siparisten teslimata tam is akisi")
    void tamIsAkisi() {
        // 1) Taha siparis verir
        LoginPage login = login().ac();
        login.girisYap("taha", "fenerbahçe1907");
        MagazaPage magaza = new MagazaPage(driver, wait).hazirBekle();
        magaza.ara("Termos", 1).sepeteEkle("Termos");
        magaza.sepetToplamiBekle("464");
        magaza.adresYaz(MagazaIT.ADRES).siparisVer();
        magaza.basariBekle("S-101 siparişi alındı.");
        magaza.bakiyeBekle("2036");
        login.cikisYap();

        // 2) Faruk (gorevli) siparisi kabul eder
        login.girisYap("faruk", "weghkraldır");
        GorevliPage gorevli = new GorevliPage(driver, wait).hazirBekle();
        gorevli.siparisBekle("S-101");
        assertThat(gorevli.siparisMetni("S-101")).contains("taha").contains("464 TL");
        gorevli.kabulEt("S-101");
        gorevli.kargoBekle("TK-1003");
        gorevli.durumBekle("TK-1003", "Kabul edildi");
        assertThat(gorevli.bekleyenSayisi()).isZero();
        login.cikisYap();

        // 3) Taha takip no / kodunu ve teslim kodunu kendi ekranindan okur
        login.girisYap("taha", "fenerbahçe1907");
        magaza.hazirBekle();
        String takipKodu = magaza.takipKodu("TK-1003");
        String teslimKodu = magaza.teslimKodu();
        assertThat(magaza.kargoSatiri("TK-1003")).contains("Kabul edildi");
        magaza.siparisMetniBekle("Takip: TK-1003");
        assertThat(magaza.bildirimler()).contains("kabul edildi").contains("Takip doğrulama kodunuz: " + takipKodu);
        login.cikisYap();

        // 4) Girissiz takip: maskelenmis kisisel bilgiler
        TakipPage takip = new TakipPage(driver, wait);
        takip.sorgula("takip/TK-1003", takipKodu);
        takip.basariBekle("Takip bilgisi bulundu.");
        takip.sonucBekle();
        assertThat(takip.durum()).isEqualTo("TK-1003 — Kabul edildi");
        assertThat(takip.gonderici()).isEqualTo("TK Ma****");
        assertThat(takip.alici()).isEqualTo("Ta** Gö**** Ka****").doesNotContain("Taha");
        assertThat(takip.telefon()).isEqualTo("05*********").doesNotContain("0500");
        assertThat(takip.hareketler()).hasSize(2);
        assertThat(takip.hareketler().get(0)).contains("Hazırlanıyor");

        // 5) Gorevli kargoyu ilerletir; yanlis teslim kodu reddedilir; dogru kodla teslim edilir
        login.girisYap("faruk", "weghkraldır");
        gorevli.hazirBekle();
        gorevli.kargoBekle("TK-1003");
        gorevli.ilerlet("TK-1003", "Transferde");
        gorevli.ilerlet("TK-1003", "Dağıtımda");

        String yanlisKod = teslimKodu.equals("0000") ? "1111" : "0000";
        gorevli.ilerletDene("TK-1003", yanlisKod, "Taha Göktuğ");
        gorevli.hataBekle("Teslimat kodu hatalı");
        assertThat(gorevli.kargoDurumu("TK-1003")).isEqualTo("Dağıtımda");

        gorevli.ilerletDene("TK-1003", teslimKodu, "Taha Göktuğ");
        gorevli.basariBekle("TK-1003 ilerletildi.");
        gorevli.durumBekle("TK-1003", "Teslim edildi");
        assertThat(gorevli.ilerletDugmeSayisi("TK-1003")).isZero();
        login.cikisYap();

        // 6) Takip ekraninda "Teslim edildi"
        takip.sorgula("TK-1003", takipKodu);
        takip.durumBekle("Teslim edildi");
        assertThat(takip.durum()).isEqualTo("TK-1003 — Teslim edildi");
        assertThat(takip.hareketler()).hasSize(5);
        assertThat(takip.hareketler().get(4)).contains("Teslim alan: Taha Göktuğ");
    }
}
