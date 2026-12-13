package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VeriDeposuTest {
    @TempDir
    Path klasor;

    @Test
    void dosyaYoksaVarsayilanVeriYuklenirVeDosyaOlusturulmaz() throws Exception {
        Path dosya = klasor.resolve("yok.dat");
        UygulamaVerisi veri = new VeriDeposu(dosya).yukle();
        assertEquals(2, veri.getKargoSistemi().kargolariGetir().size());
        assertEquals(0, veri.getHesapServisi().girisYap("admin", "admin123").getBakiye());
        assertFalse(java.nio.file.Files.exists(dosya));
    }

    @Test
    void kaydetKlasorYoksaOlustururVeGeciciDosyaBirakmaz() throws Exception {
        Path dosya = klasor.resolve("alt").resolve("klasor").resolve("kayit.dat");
        VeriDeposu depo = new VeriDeposu(dosya);
        depo.kaydet(depo.yukle());
        assertTrue(java.nio.file.Files.exists(dosya));
        try (var akis = java.nio.file.Files.list(dosya.getParent())) {
            assertEquals(1, akis.count(), "gecici tk-kayit-*.tmp dosyasi kalmamali");
        }
    }

    @Test
    void ustuneYazmaSonSurumuKorur() throws Exception {
        VeriDeposu depo = new VeriDeposu(klasor.resolve("kayit.dat"));
        UygulamaVerisi veri = depo.yukle();
        depo.kaydet(veri);
        veri.getHesapServisi().bakiyeYukle(veri.getHesapServisi().girisYap("admin", "admin123"), "taha", 700);
        depo.kaydet(veri);
        assertEquals(3200, depo.yukle().getHesapServisi().girisYap("taha", "fenerbahçe1907").getBakiye());
    }

    @Test
    void bozukDosyaIOExceptionFirlatir() throws Exception {
        Path dosya = klasor.resolve("bozuk.dat");
        java.nio.file.Files.writeString(dosya, "bu bir java serilestirme dosyasi degil");
        assertThrows(java.io.IOException.class, () -> new VeriDeposu(dosya).yukle());
    }

    @Test
    void baskaTurdekiSerilestirilmisNesneGecersizBicimHatasiVerir() throws Exception {
        Path dosya = klasor.resolve("yanlis-tur.dat");
        try (var cikis = new java.io.ObjectOutputStream(java.nio.file.Files.newOutputStream(dosya))) {
            cikis.writeObject("sadece bir metin");
        }
        java.io.IOException hata = assertThrows(java.io.IOException.class, () -> new VeriDeposu(dosya).yukle());
        assertEquals("Kayıt dosyasının biçimi geçersiz.", hata.getMessage());
    }

    @Test
    void kargoDurumuVeBildirimlerDeKorunur() throws Exception {
        VeriDeposu depo = new VeriDeposu(klasor.resolve("kayit.dat"));
        UygulamaVerisi veri = depo.yukle();
        Hesap taha = veri.getHesapServisi().girisYap("taha", "fenerbahçe1907");
        int bildirimSayisi = veri.getKargoSistemi().bildirimleriGetir(taha).size();
        depo.kaydet(veri);

        UygulamaVerisi acilan = depo.yukle();
        Hesap tahaYeni = acilan.getHesapServisi().girisYap("taha", "fenerbahçe1907");
        assertEquals(KargoDurumu.TRANSFERDE, acilan.getKargoSistemi().kargoBul("TK-1001").getDurum());
        assertEquals(bildirimSayisi, acilan.getKargoSistemi().bildirimleriGetir(tahaYeni).size());
        assertEquals(veri.getKargoSistemi().kargoBul("TK-1001").getTakipKodu(),
            acilan.getKargoSistemi().kargoBul("TK-1001").getTakipKodu());
    }

    @Test
    void siparisKapatipAcincaHesaplaBirlikteKorunur() throws Exception {
        VeriDeposu depo = new VeriDeposu(klasor.resolve("kayit.dat"));
        UygulamaVerisi veri = depo.yukle();
        Hesap musteri = veri.getHesapServisi().girisYap("taha", "fenerbahçe1907");
        musteri.sepeteEkle(veri.getKargoSistemi().getUrunler().get(0), 1);
        Siparis siparis = veri.getKargoSistemi().sepettenSiparisOlustur(musteri,
            "Malatya Battalgazi Fırat Mahallesi Atatürk Sokak No 15");
        depo.kaydet(veri);

        UygulamaVerisi acilan = depo.yukle();
        Hesap giris = acilan.getHesapServisi().girisYap("taha", "fenerbahçe1907");
        assertEquals(1, acilan.getKargoSistemi().getSiparisler(giris).size());
        assertEquals(siparis.getNumara(), acilan.getKargoSistemi().getSiparisler(giris).get(0).getNumara());
        assertEquals(musteri.getBakiye(), giris.getBakiye());
    }
}
