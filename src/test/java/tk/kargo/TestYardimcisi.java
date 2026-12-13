package tk.kargo;

import java.util.List;

/** Birim testlerinin ortak kurulum yardimcisi (test degildir). */
final class TestYardimcisi {
    static final String ADRES = "Malatya Battalgazi Fırat Mahallesi Atatürk Sokak No 15";
    static final String GONDERICI_TEL = "05551112233";
    static final String ALICI_TEL = "05554445566";

    private static final List<Konum> ROTA = List.of(
        new Konum("TK Mağaza", 38.356, 38.256),
        new Konum("Kargo kabul", 38.361, 38.279),
        new Konum("Malatya aktarma", 38.355, 38.309),
        new Konum("Dağıtım merkezi", 38.346, 38.338),
        new Konum("Teslimat noktası", 38.338, 38.366));

    static {
        // Mockito 5.18 (Byte Buddy) JDK 25 gibi yeni surumlerde deneysel mod ister; JDK 21 icin zararsizdir.
        System.setProperty("net.bytebuddy.experimental", "true");
    }

    private TestYardimcisi() {}

    static List<Konum> rota() { return ROTA; }

    static Kargo kargo(double agirlikKg) {
        return new Kargo("TK-1", new Gonderici("Ali Veli", GONDERICI_TEL),
            new Alici("Ayşe Yılmaz", ALICI_TEL, "Malatya Merkez Atatürk Caddesi"),
            "Kitap", "1234", "123456", agirlikKg);
    }

    static Kargo kargo() { return kargo(1.0); }

    /** Kargoyu verilen sayida adim ilerletir (dagitimdan sonrasi icin dogru teslim kodu verilir). */
    static Kargo ilerlet(Kargo kargo, int adim) {
        for (int i = 0; i < adim; i++) kargo.ilerlet(ROTA, kargo.getTeslimKodu());
        return kargo;
    }

    static Kargo dagitimda() { return ilerlet(kargo(), 3); }

    static Hesap musteriOlustur(HesapServisi servis, String kullaniciAdi, String telefon) {
        Hesap yonetici = servis.girisYap("admin", "admin123");
        return servis.kullaniciOlustur(yonetici, kullaniciAdi, "1234", "Test Kullanıcı", telefon, HesapRolu.MUSTERI);
    }

    static Hesap gorevliHesabi(HesapServisi servis, String kullaniciAdi, String telefon) {
        Hesap yonetici = servis.girisYap("admin", "admin123");
        return servis.kullaniciOlustur(yonetici, kullaniciAdi, "1234", "Görevli Kişi", telefon, HesapRolu.GOREVLI);
    }

    static Urun urun(int fiyat, double agirlikKg) {
        return new Urun(99, "Deneme", "Test ürünü", fiyat, agirlikKg);
    }
}
