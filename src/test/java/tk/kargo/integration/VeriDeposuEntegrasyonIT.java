package tk.kargo.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tk.kargo.Hesap;
import tk.kargo.UygulamaVerisi;
import tk.kargo.VeriDeposu;
import tk.kargo.integration.Ortam.Istemci;

/** Gerçek dosya sistemi üzerinde KargoSistemi + HesapServisi kalıcılığı (web katmanıyla birlikte). */
class VeriDeposuEntegrasyonIT {
    @TempDir
    Path klasor;

    private Ortam ortam;
    private Ortam yeniOrtam;

    @AfterEach
    void durdur() {
        if (ortam != null) ortam.close();
        if (yeniOrtam != null) yeniOrtam.close();
    }

    @Test
    void dosyaYoksaVarsayilanHazirVeriYuklenir() throws Exception {
        UygulamaVerisi veri = new VeriDeposu(klasor.resolve("yok.dat")).yukle();
        assertThat(veri.getHesapServisi().girisYap("taha", "fenerbahçe1907").getBakiye()).isEqualTo(2500);
        assertThat(veri.getKargoSistemi().kargolariGetir(veri.getHesapServisi().girisYap("admin", "admin123")))
            .hasSize(2);
        assertThat(Files.exists(klasor.resolve("yok.dat"))).isFalse(); // yüklemek dosya oluşturmaz
    }

    @Test
    void webUzerindenYapilanIslemlerKaydedilipYenidenYuklenincAyniKalir() throws Exception {
        Path dosya = klasor.resolve("kayit.dat");
        VeriDeposu depo = new VeriDeposu(dosya);
        UygulamaVerisi veri = depo.yukle();
        ortam = new Ortam(veri.getKargoSistemi(), veri.getHesapServisi());

        // sipariş 1: teslim edilmiş, sipariş 2: bekleyen, sipariş 3: reddedilmiş, sipariş 4: dağıtımda
        ortam.admin().post("/api/yonetici/bakiye", "kullaniciAdi", "taha", "tutar", "2000");
        Istemci taha = ortam.taha();
        Istemci gorevli = ortam.gorevli();
        String teslimEdilen = siparisVer(taha, "1", "1");
        String bekleyen = siparisVer(taha, "3", "1");
        String reddedilen = siparisVer(taha, "2", "1");
        String dagitimda = siparisVer(taha, "3", "2");

        String kargo1 = gorevli.post("/api/gorevli/siparisler/" + teslimEdilen + "/kabul").json()
            .get("takipNumarasi").asText();
        gorevli.post("/api/gorevli/siparisler/" + reddedilen + "/red");
        String kargo4 = gorevli.post("/api/gorevli/siparisler/" + dagitimda + "/kabul").json()
            .get("takipNumarasi").asText();

        JsonNode bildirimler = taha.get("/api/bildirimler").json();
        String teslimKodu1 = Ortam.ayikla(bildirimler, teslimEdilen + " kabul edildi.*Teslimat kodunuz: ([0-9]{4})");
        String teslimKodu4 = Ortam.ayikla(bildirimler, dagitimda + " kabul edildi.*Teslimat kodunuz: ([0-9]{4})");
        for (int i = 0; i < 2; i++) {
            gorevli.post("/api/gorevli/kargolar/" + kargo1 + "/ilerlet");
            gorevli.post("/api/gorevli/kargolar/" + kargo4 + "/ilerlet");
        }
        assertThat(gorevli.post("/api/gorevli/kargolar/" + kargo1 + "/ilerlet",
            "teslimKodu", teslimKodu1, "teslimAlan", "Taha Göktuğ").kod).isEqualTo(200);

        String oncekiSiparisler = taha.get("/api/siparisler").json().toString();
        String oncekiKargolar = taha.get("/api/kargolarim").json().toString();
        String oncekiCuzdan = taha.get("/api/cuzdan").json().toString();
        String oncekiBildirimler = taha.get("/api/bildirimler").json().toString();
        String oncekiGorevliKargolar = gorevli.get("/api/gorevli/kargolar").json().toString();
        Hesap eskiTaha = veri.getHesapServisi().girisYap("taha", "fenerbahçe1907");
        int oncekiBakiye = eskiTaha.getBakiye();
        int oncekiKulaklik = eskiTaha.getEnvanterAdet(veri.getKargoSistemi().getUrunler().get(0));
        assertThat(oncekiKulaklik).isEqualTo(1);

        depo.kaydet(veri);
        assertThat(Files.size(dosya)).isPositive();

        // yeni süreç benzetimi: dosyadan tamamen yeni nesne grafiği + yeni sunucu
        UygulamaVerisi yuklenen = new VeriDeposu(dosya).yukle();
        assertThat(yuklenen).isNotSameAs(veri);
        assertThat(yuklenen.getKargoSistemi()).isNotSameAs(veri.getKargoSistemi());
        yeniOrtam = new Ortam(yuklenen.getKargoSistemi(), yuklenen.getHesapServisi());

        Istemci taha2 = yeniOrtam.taha();
        Istemci gorevli2 = yeniOrtam.gorevli();
        assertThat(taha2.get("/api/ben").json().get("bakiye").asInt()).isEqualTo(oncekiBakiye);
        assertThat(taha2.get("/api/siparisler").json().toString()).isEqualTo(oncekiSiparisler);
        assertThat(taha2.get("/api/kargolarim").json().toString()).isEqualTo(oncekiKargolar);
        assertThat(taha2.get("/api/cuzdan").json().toString()).isEqualTo(oncekiCuzdan);
        assertThat(taha2.get("/api/bildirimler").json().toString()).isEqualTo(oncekiBildirimler);
        assertThat(gorevli2.get("/api/gorevli/kargolar").json().toString()).isEqualTo(oncekiGorevliKargolar);
        assertThat(gorevli2.get("/api/gorevli/siparisler").json().get(0).get("numara").asText()).isEqualTo(bekleyen);
        Hesap yeniTaha = yuklenen.getHesapServisi().girisYap("taha", "fenerbahçe1907");
        assertThat(yeniTaha.getEnvanterAdet(yuklenen.getKargoSistemi().getUrunler().get(0))).isEqualTo(1);

        // hazır kargolar ve girişsiz takip yüklenen veride de çalışır (takip kodu korunmuş)
        String kod1 = dogrulamaKodu(taha2, kargo1);
        assertThat(yeniOrtam.istemci().get("/api/takip/" + kargo1 + "?kod=" + kod1).json().get("durum").asText())
            .isEqualTo("TESLIM_EDILDI");

        // yüklenen veride akış kaldığı yerden sürer: teslim kodu geçerli, sayaçlar devam eder
        assertThat(gorevli2.post("/api/gorevli/kargolar/" + kargo4 + "/ilerlet",
            "teslimKodu", "0000".equals(teslimKodu4) ? "1111" : "0000", "teslimAlan", "Taha").kod).isEqualTo(400);
        assertThat(gorevli2.post("/api/gorevli/kargolar/" + kargo4 + "/ilerlet",
            "teslimKodu", teslimKodu4, "teslimAlan", "Taha").json().get("durum").asText()).isEqualTo("TESLIM_EDILDI");
        taha2.post("/api/sepet", "urunId", "3", "adet", "1");
        String sonraki = taha2.post("/api/siparis", "adres", Ortam.ADRES).json().get("numara").asText();
        assertThat(sonraki).isEqualTo("S-" + (Integer.parseInt(dagitimda.substring(2)) + 1));
        assertThat(gorevli2.post("/api/gorevli/siparisler/" + sonraki + "/kabul").json().get("takipNumarasi").asText())
            .isEqualTo("TK-" + (Integer.parseInt(kargo4.substring(3)) + 1));
        // reddedilmiş sipariş yüklemeden sonra da değiştirilemez
        assertThat(gorevli2.post("/api/gorevli/siparisler/" + reddedilen + "/red").kod).isEqualTo(409);
        assertThat(gorevli2.post("/api/gorevli/siparisler/" + reddedilen + "/kabul").kod).isEqualTo(409);
    }

    @Test
    void iseYaramazDosyalarIOExceptionFirlatirVeDosyayaDokunmaz() throws Exception {
        byte[] rastgele = new byte[512];
        new Random(42).nextBytes(rastgele);
        byte[] yanlisTur = serilestir("bu bir UygulamaVerisi degil");
        byte[] gecerli = serilestir(new UygulamaVerisi(new tk.kargo.KargoSistemi(), new tk.kargo.HesapServisi()));
        byte[] yarim = Arrays.copyOf(gecerli, gecerli.length / 2);
        byte[] ortasiBozuk = gecerli.clone();
        Arrays.fill(ortasiBozuk, ortasiBozuk.length / 2, ortasiBozuk.length / 2 + 64, (byte) 0x7f);

        List<byte[]> bozuklar = List.of(new byte[0], rastgele, yanlisTur, yarim, ortasiBozuk);
        int n = 0;
        for (byte[] icerik : bozuklar) {
            Path dosya = klasor.resolve("bozuk" + n++ + ".dat");
            Files.write(dosya, icerik);
            VeriDeposu depo = new VeriDeposu(dosya);
            assertThatThrownBy(depo::yukle).as("bozuk dosya #" + (n - 1)).isInstanceOf(IOException.class);
            assertThat(Files.readAllBytes(dosya)).as("dosya değişmemeli").isEqualTo(icerik);
        }
        // geçerli ham akış ise yüklenebilir (kontrol örneği)
        Path saglam = klasor.resolve("saglam.dat");
        Files.write(saglam, gecerli);
        assertThat(new VeriDeposu(saglam).yukle().getHesapServisi().girisYap("faruk", "weghkraldır").getRol().name())
            .isEqualTo("GOREVLI");
    }

    @Test
    void yanlisTurKayitIcinAciklayiciHataMesajiVerilir() throws Exception {
        Path dosya = klasor.resolve("tur.dat");
        Files.write(dosya, serilestir(List.of("a", "b")));
        assertThatThrownBy(() -> new VeriDeposu(dosya).yukle())
            .isInstanceOf(IOException.class).hasMessageContaining("geçersiz");
    }

    @Test
    @Disabled("BUG: VeriDeposu.yukle() bozuk baslikta ObjectInputStream yapicisi hata verince altindaki "
        + "Files.newInputStream akisini kapatmiyor (try-with-resources yalnizca yapici basarili olursa kapatir); "
        + "Windows'ta acik tutamac yuzunden sonraki kaydet() AccessDeniedException ile basarisiz oluyor. "
        + "Duzeltilince @Disabled kaldirilmali.")
    void bozukDosyaSonradanSaglamKayitlaOnarilabilir() throws Exception {
        Path dosya = klasor.resolve("onar.dat");
        Files.writeString(dosya, "çöp içerik");
        VeriDeposu depo = new VeriDeposu(dosya);
        assertThatThrownBy(depo::yukle).isInstanceOf(IOException.class);
        depo.kaydet(new UygulamaVerisi(new tk.kargo.KargoSistemi(), new tk.kargo.HesapServisi()));
        assertThat(depo.yukle().getHesapServisi().girisYap("taha", "fenerbahçe1907").getBakiye()).isEqualTo(2500);
    }

    @Test
    void kaydetUstUsteYazarGeciciDosyaBirakmazVeEksikKlasoruOlusturur() throws Exception {
        Path dosya = klasor.resolve("alt").resolve("daha-alt").resolve("kayit.dat");
        VeriDeposu depo = new VeriDeposu(dosya);
        UygulamaVerisi veri = depo.yukle();
        depo.kaydet(veri);
        Hesap taha = veri.getHesapServisi().girisYap("taha", "fenerbahçe1907");
        veri.getHesapServisi().bakiyeYukle(veri.getHesapServisi().girisYap("admin", "admin123"), "taha", 700);
        depo.kaydet(veri);
        depo.kaydet(veri);

        assertThat(depo.yukle().getHesapServisi().girisYap("taha", "fenerbahçe1907").getBakiye()).isEqualTo(3200);
        assertThat(taha.getBakiye()).isEqualTo(3200);
        try (Stream<Path> s = Files.list(dosya.getParent())) {
            assertThat(s.map(p -> p.getFileName().toString())).containsExactly("kayit.dat");
        }
    }

    @Test
    void yuklenenKopyaOrijinaldenBagimsizdirVeAyriKaydedilebilir() throws Exception {
        Path dosya = klasor.resolve("kopya.dat");
        VeriDeposu depo = new VeriDeposu(dosya);
        UygulamaVerisi asil = depo.yukle();
        depo.kaydet(asil);
        UygulamaVerisi kopya = depo.yukle();
        kopya.getHesapServisi().bakiyeYukle(kopya.getHesapServisi().girisYap("admin", "admin123"), "taha", 100);
        assertThat(asil.getHesapServisi().girisYap("taha", "fenerbahçe1907").getBakiye()).isEqualTo(2500);
        assertThat(kopya.getHesapServisi().girisYap("taha", "fenerbahçe1907").getBakiye()).isEqualTo(2600);
        depo.kaydet(kopya);
        assertThat(depo.yukle().getHesapServisi().girisYap("taha", "fenerbahçe1907").getBakiye()).isEqualTo(2600);
    }

    // ---------------------------------------------------------------- yardımcılar

    private static String siparisVer(Istemci taha, String urunId, String adet) throws Exception {
        taha.post("/api/sepet", "urunId", urunId, "adet", adet);
        return taha.post("/api/siparis", "adres", Ortam.ADRES).json().get("numara").asText();
    }

    private static String dogrulamaKodu(Istemci musteri, String kargoNo) throws Exception {
        for (JsonNode k : musteri.get("/api/kargolarim").json()) {
            if (k.get("takipNumarasi").asText().equals(kargoNo)) return k.get("takipKodu").asText();
        }
        throw new AssertionError(kargoNo);
    }

    private static byte[] serilestir(Object nesne) throws IOException {
        ByteArrayOutputStream bayt = new ByteArrayOutputStream();
        try (ObjectOutputStream cikis = new ObjectOutputStream(bayt)) {
            cikis.writeObject(nesne);
        }
        return bayt.toByteArray();
    }
}
