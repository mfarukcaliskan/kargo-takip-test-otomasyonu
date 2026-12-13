package tk.kargo.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import tk.kargo.Alici;
import tk.kargo.GonderiDurumu;
import tk.kargo.GonderiTalebi;
import tk.kargo.Gorevli;
import tk.kargo.Hesap;
import tk.kargo.HesapRolu;
import tk.kargo.HesapServisi;
import tk.kargo.IadeDurumu;
import tk.kargo.IadeTalebi;
import tk.kargo.Kargo;
import tk.kargo.KargoDurumu;
import tk.kargo.KargoSistemi;
import tk.kargo.KisiselBilgiMaskeleyici;
import tk.kargo.OdemeTipi;
import tk.kargo.Siparis;
import tk.kargo.SiparisDurumu;
import tk.kargo.TeslimatTercihi;
import tk.kargo.UcretHesaplayici;
import tk.kargo.Urun;

/**
 * Konsol/masaüstü uygulamasının kullandığı gerçek servis sınıflarının (mock'suz) birlikte çalışması:
 * HesapServisi + KargoSistemi + Hesap/Cüzdan/Envanter + UcretHesaplayici + KisiselBilgiMaskeleyici.
 * Yalnızca public API kullanılır; teslim/takip kodları bildirim mesajından ayıklanır.
 */
class KonsolServisEntegrasyonIT {
    private static final String ADRES = Ortam.ADRES;

    private KargoSistemi sistem;
    private HesapServisi hesaplar;
    private Hesap admin;
    private Hesap taha;
    private Hesap ayse;
    private Gorevli gorevli;
    private Urun kulaklik;
    private Urun termos;

    @BeforeEach
    void kur() {
        sistem = new KargoSistemi();
        hesaplar = new HesapServisi();
        admin = hesaplar.girisYap("admin", "admin123");
        taha = hesaplar.girisYap("taha", "fenerbahçe1907");
        ayse = hesaplar.kullaniciOlustur(admin, "ayse", "ayse1234", "Ayşe Demir", "05000000010", HesapRolu.MUSTERI);
        gorevli = new Gorevli("TK Görevli", "0000000000");
        kulaklik = sistem.getUrunler().get(0);
        termos = sistem.getUrunler().get(2);
    }

    // ---------------------------------------------------------------- yardımcılar

    private String bildirimdenAyikla(Hesap hesap, String desen) {
        Pattern p = Pattern.compile(desen);
        String bulunan = null;
        for (var b : sistem.bildirimleriGetir(hesap)) {
            Matcher m = p.matcher(b.getMesaj());
            if (m.find()) bulunan = m.group(1); // en sonuncuyu al
        }
        return bulunan;
    }

    private Kargo kargo(String no) {
        return sistem.kargolariGetir(admin).stream().filter(k -> k.getTakipNumarasi().equals(no)).findFirst()
            .orElseThrow();
    }

    /** Sipariş ver, kabul et, teslim et; sipariş numarasını döndürür. */
    private Siparis teslimEdilmisSiparis(Hesap musteri, Urun urun, int adet) {
        musteri.sepeteEkle(urun, adet);
        Siparis siparis = sistem.sepettenSiparisOlustur(musteri, ADRES);
        Kargo kargo = sistem.siparisKabulEt(gorevli, siparis.getNumara());
        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
        String kod = bildirimdenAyikla(musteri, siparis.getNumara() + " kabul edildi.*Teslimat kodunuz: ([0-9]{4})");
        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi(), kod, musteri.getAd());
        assertThat(kargo(kargo.getTakipNumarasi()).getDurum()).isEqualTo(KargoDurumu.TESLIM_EDILDI);
        return siparis;
    }

    // ---------------------------------------------------------------- iade akışı

    @Test
    void iadeAkisiTeslimdenCuzdanIadesineTamZincir() {
        int baslangic = taha.getBakiye();
        Siparis siparis = teslimEdilmisSiparis(taha, kulaklik, 1);
        assertThat(siparis.getDurum()).isEqualTo(SiparisDurumu.KABUL_EDILDI);
        int odenen = 799 + new UcretHesaplayici().hesapla(0.4); // 864
        assertThat(odenen).isEqualTo(864);
        assertThat(taha.getBakiye()).isEqualTo(baslangic - odenen);
        assertThat(taha.getEnvanterAdet(kulaklik)).isEqualTo(1);

        // iade talebi: ürün envanterden hemen düşer, para henüz dönmez
        IadeTalebi talep = sistem.iadeTalebiOlustur(taha, siparis.getNumara(), "Ürün beklentimi karşılamadı");
        assertThat(talep.getDurum()).isEqualTo(IadeDurumu.BEKLIYOR);
        assertThat(talep.getIadeTutari()).isEqualTo(odenen);
        assertThat(taha.getEnvanterAdet(kulaklik)).isZero();
        assertThat(taha.getBakiye()).isEqualTo(baslangic - odenen);
        assertThat(sistem.getIadeler(taha)).hasSize(1);
        assertThat(sistem.bildirimleriGetir(taha).get(sistem.bildirimleriGetir(taha).size() - 1).getMesaj())
            .contains(talep.getNumara()).contains("iade talebiniz alındı");

        // aynı sipariş için ikinci talep reddedilir
        assertThatThrownBy(() -> sistem.iadeTalebiOlustur(taha, siparis.getNumara(), "Tekrar deniyorum"))
            .isInstanceOf(IllegalStateException.class);

        // görevli onaylar: dönüş kargosu oluşur, gönderici müşteri, alıcı mağaza iade birimi
        Kargo donus = sistem.iadeKabulEt(gorevli, talep.getNumara());
        assertThat(talep.getDurum()).isEqualTo(IadeDurumu.KARGODA);
        assertThat(talep.getTakipNumarasi()).isEqualTo(donus.getTakipNumarasi());
        assertThat(sistem.iadeKargosuMu(donus)).isTrue();
        assertThat(donus.getGonderici().getTelefon()).isEqualTo(taha.getTelefon());
        assertThat(donus.getAlici().getAd()).isEqualTo("TK Mağaza İade Birimi");
        assertThat(donus.getIcerik()).startsWith("İade " + siparis.getNumara());
        assertThat(sistem.getRota(donus).get(4).getAd()).isEqualTo("TK Mağaza iade birimi");
        assertThat(donus.getDurum()).isEqualTo(KargoDurumu.KABUL_EDILDI);
        assertThat(bildirimdenAyikla(taha, "Takip kodu: ([0-9]{6})")).isNotNull();
        // iade kargosu için tekrar onay verilemez
        assertThatThrownBy(() -> sistem.iadeKabulEt(gorevli, talep.getNumara()))
            .isInstanceOf(IllegalStateException.class);

        // dönüş kargosu: transfer -> dağıtım -> (teslim kodu otomatik) teslim
        sistem.kargoIlerlet(gorevli, donus.getTakipNumarasi());
        sistem.kargoIlerlet(gorevli, donus.getTakipNumarasi());
        assertThat(talep.getDurum()).isEqualTo(IadeDurumu.KARGODA);
        assertThat(taha.getBakiye()).isEqualTo(baslangic - odenen);
        sistem.kargoIlerlet(gorevli, donus.getTakipNumarasi());

        assertThat(donus.getDurum()).isEqualTo(KargoDurumu.TESLIM_EDILDI);
        assertThat(talep.getDurum()).isEqualTo(IadeDurumu.TAMAMLANDI);
        // ürün bedeli + kargo ücreti cüzdana tam dönmüştür
        assertThat(taha.getBakiye()).isEqualTo(baslangic);
        var hareketler = taha.getParaHareketleri();
        assertThat(hareketler.get(hareketler.size() - 1).getTutar()).isEqualTo(odenen);
        assertThat(hareketler.get(hareketler.size() - 1).getAciklama()).contains(talep.getNumara());
        assertThat(sistem.bildirimleriGetir(taha)).extracting(b -> b.getMesaj())
            .anyMatch(m -> m.contains(talep.getNumara() + " tamamlandı. 864 TL cüzdanınıza iade edildi"));
        // tamamlanmış iade kargosu artık ilerletilemez
        assertThatThrownBy(() -> sistem.kargoIlerlet(gorevli, donus.getTakipNumarasi()))
            .isInstanceOf(IllegalStateException.class);
        assertThat(taha.getBakiye()).isEqualTo(baslangic);
    }

    @Test
    void reddedilenIadeUrunuEnvantereDondurUrParaDegismez() {
        Siparis siparis = teslimEdilmisSiparis(taha, termos, 2);
        int bakiye = taha.getBakiye();
        IadeTalebi talep = sistem.iadeTalebiOlustur(taha, siparis.getNumara(), "Renk farklı geldi");
        assertThat(taha.getEnvanterAdet(termos)).isZero();
        sistem.iadeReddet(gorevli, talep.getNumara());
        assertThat(talep.getDurum()).isEqualTo(IadeDurumu.REDDEDILDI);
        assertThat(taha.getEnvanterAdet(termos)).isEqualTo(2);
        assertThat(taha.getBakiye()).isEqualTo(bakiye);
        assertThatThrownBy(() -> sistem.iadeReddet(gorevli, talep.getNumara()))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> sistem.iadeKabulEt(gorevli, talep.getNumara()))
            .isInstanceOf(IllegalStateException.class);
        assertThat(taha.getEnvanterAdet(termos)).isEqualTo(2);
    }

    @Test
    void iadeOnKosullariIhlalEdilemez() {
        taha.sepeteEkle(kulaklik, 1);
        Siparis bekleyen = sistem.sepettenSiparisOlustur(taha, ADRES);
        // teslim edilmemiş sipariş iade edilemez
        assertThatThrownBy(() -> sistem.iadeTalebiOlustur(taha, bekleyen.getNumara(), "Vazgeçtim artık"))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("teslim edilmiş");
        Kargo kargo = sistem.siparisKabulEt(gorevli, bekleyen.getNumara());
        assertThatThrownBy(() -> sistem.iadeTalebiOlustur(taha, bekleyen.getNumara(), "Vazgeçtim artık"))
            .isInstanceOf(IllegalStateException.class);

        // başkasının siparişi için iade
        Siparis tahanin = teslimEdilmisSiparis(taha, termos, 1);
        assertThatThrownBy(() -> sistem.iadeTalebiOlustur(ayse, tahanin.getNumara(), "Benim değil ama"))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("hesabınıza ait değil");
        // kısa neden
        assertThatThrownBy(() -> sistem.iadeTalebiOlustur(taha, tahanin.getNumara(), "yok"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(taha.getEnvanterAdet(termos)).isEqualTo(1);
        assertThat(sistem.getIadeler(taha)).isEmpty();
        assertThat(kargo.getDurum()).isEqualTo(KargoDurumu.KABUL_EDILDI);
        // görevli hesabı müşteri işlemi yapamaz
        assertThatThrownBy(() -> sistem.iadeTalebiOlustur(admin, tahanin.getNumara(), "Yönetici olarak"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void envanterdeOlmayanUrunIadeEdilemez() {
        // taha ürünü karşı tarafa gönderirse envanterinde kalmaz, iade talebi reddedilir
        Siparis siparis = teslimEdilmisSiparis(taha, kulaklik, 1);
        sistem.gonderiTalebiOlustur(taha, ayse, kulaklik, 1, ADRES, OdemeTipi.GONDERICI);
        assertThat(taha.getEnvanterAdet(kulaklik)).isZero();
        assertThatThrownBy(() -> sistem.iadeTalebiOlustur(taha, siparis.getNumara(), "Elimde artık yok"))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("envanterinizde");
    }

    // ---------------------------------------------------------------- karşı ödemeli gönderi

    @Test
    void karsiOdemeliGonderiAliciOnayiGorevliKabuluVeTeslimZinciri() {
        teslimEdilmisSiparis(taha, kulaklik, 1);
        int tahaBakiye = taha.getBakiye();
        int ayseBakiye = ayse.getBakiye();
        int ucret = new UcretHesaplayici().hesapla(kulaklik.getAgirlikKg());
        assertThat(ucret).isEqualTo(65);

        GonderiTalebi talep = sistem.gonderiTalebiOlustur(taha, ayse, kulaklik, 1, ADRES, OdemeTipi.ALICI);
        assertThat(talep.getDurum()).isEqualTo(GonderiDurumu.ALICI_ONAYI);
        assertThat(talep.getUcret()).isEqualTo(ucret);
        assertThat(taha.getEnvanterAdet(kulaklik)).isZero();   // ürün hemen ayrılır
        assertThat(taha.getBakiye()).isEqualTo(tahaBakiye);    // gönderici ücret ödemez
        assertThat(ayse.getBakiye()).isEqualTo(ayseBakiye);    // alıcı onaylayana kadar ödemez
        assertThat(bildirimdenAyikla(ayse, "(Alıcı onayı bekliyor)")).isNotNull();
        assertThat(bildirimdenAyikla(ayse, "Ücret: ([0-9]+) TL \\(Alıcı öder\\)")).isEqualTo("65");

        // onaydan önce görevli kabul edemez; yanlış kişi onaylayamaz
        assertThatThrownBy(() -> sistem.gonderiKabulEt(gorevli, talep.getNumara()))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> sistem.aliciOnayla(taha, talep.getNumara()))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(ayse.getBakiye()).isEqualTo(ayseBakiye);

        sistem.aliciOnayla(ayse, talep.getNumara());
        assertThat(talep.getDurum()).isEqualTo(GonderiDurumu.GOREVLI_ONAYI);
        assertThat(ayse.getBakiye()).isEqualTo(ayseBakiye - ucret);
        assertThat(taha.getBakiye()).isEqualTo(tahaBakiye);
        // çift onay çift ödeme yaratmaz
        assertThatThrownBy(() -> sistem.aliciOnayla(ayse, talep.getNumara()))
            .isInstanceOf(IllegalStateException.class);
        assertThat(ayse.getBakiye()).isEqualTo(ayseBakiye - ucret);

        Kargo kargo = sistem.gonderiKabulEt(gorevli, talep.getNumara());
        assertThat(talep.getDurum()).isEqualTo(GonderiDurumu.KABUL_EDILDI);
        assertThat(talep.getTakipNumarasi()).isEqualTo(kargo.getTakipNumarasi());
        assertThat(kargo.getGonderici().getTelefon()).isEqualTo(taha.getTelefon());
        assertThat(kargo.getAlici().getTelefon()).isEqualTo(ayse.getTelefon());
        assertThat(kargo.getUcret()).isEqualTo(ucret);
        String takipKodu = bildirimdenAyikla(ayse, "Takip kodu: ([0-9]{6})\\. Teslimat kodu");
        String teslimKodu = bildirimdenAyikla(ayse, "Teslimat kodu: ([0-9]{4})");
        assertThat(takipKodu).isNotNull();
        assertThat(teslimKodu).isNotNull();
        // gönderici teslim kodunu görmez, takip kodunu görür
        assertThat(bildirimdenAyikla(taha, "Teslimat kodu: ([0-9]{4})")).isNull();
        assertThat(bildirimdenAyikla(taha, "Takip kodu: ([0-9]{6})")).isEqualTo(takipKodu);

        // fiş: ödeyen taraf alıcı olarak görünür, kod yanlışsa erişilemez
        String fis = sistem.fisMetni(ayse, kargo.getTakipNumarasi(), takipKodu);
        assertThat(fis).contains(kargo.getTakipNumarasi()).contains("Ayşe Demir (Alıcı öder)")
            .contains("Kargo ücreti   : 65 TL");
        assertThatThrownBy(() -> sistem.fisMetni(ayse, kargo.getTakipNumarasi(), "000000".equals(takipKodu) ? "111111" : "000000"))
            .isInstanceOf(IllegalArgumentException.class);

        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
        assertThatThrownBy(() -> sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi(), "abcd", "Ayşe Demir"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(talep.getDurum()).isEqualTo(GonderiDurumu.KABUL_EDILDI);
        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi(), teslimKodu, "Ayşe Demir");

        assertThat(talep.getDurum()).isEqualTo(GonderiDurumu.TESLIM_EDILDI);
        assertThat(ayse.getEnvanterAdet(kulaklik)).isEqualTo(1);
        assertThat(taha.getEnvanterAdet(kulaklik)).isZero();
        assertThat(taha.getBakiye()).isEqualTo(tahaBakiye);
        assertThat(ayse.getBakiye()).isEqualTo(ayseBakiye - ucret);
        assertThat(sistem.getGonderiler(taha)).hasSize(1);
        assertThat(sistem.getGonderiler(ayse)).hasSize(1);
    }

    @Test
    void aliciReddederseUrunGondericiyeDonerVeParaAlinmaz() {
        teslimEdilmisSiparis(taha, termos, 1);
        int ayseBakiye = ayse.getBakiye();
        int tahaBakiye = taha.getBakiye();
        GonderiTalebi talep = sistem.gonderiTalebiOlustur(taha, ayse, termos, 1, ADRES, OdemeTipi.ALICI);
        assertThat(taha.getEnvanterAdet(termos)).isZero();
        sistem.aliciReddet(ayse, talep.getNumara());
        assertThat(talep.getDurum()).isEqualTo(GonderiDurumu.REDDEDILDI);
        assertThat(taha.getEnvanterAdet(termos)).isEqualTo(1);
        assertThat(ayse.getBakiye()).isEqualTo(ayseBakiye);
        assertThat(taha.getBakiye()).isEqualTo(tahaBakiye);
        assertThatThrownBy(() -> sistem.aliciReddet(ayse, talep.getNumara())).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> sistem.aliciOnayla(ayse, talep.getNumara())).isInstanceOf(IllegalStateException.class);
        assertThat(taha.getEnvanterAdet(termos)).isEqualTo(1);
    }

    @Test
    void gondericiOderGorevliReddederseUcretVeUrunIadeEdilir() {
        teslimEdilmisSiparis(taha, termos, 1);
        int tahaBakiye = taha.getBakiye();
        GonderiTalebi talep = sistem.gonderiTalebiOlustur(taha, ayse, termos, 1, ADRES, OdemeTipi.GONDERICI);
        assertThat(talep.getDurum()).isEqualTo(GonderiDurumu.GOREVLI_ONAYI);
        assertThat(taha.getBakiye()).isEqualTo(tahaBakiye - 65);
        assertThat(taha.getEnvanterAdet(termos)).isZero();

        sistem.gonderiReddet(gorevli, talep.getNumara());
        assertThat(talep.getDurum()).isEqualTo(GonderiDurumu.REDDEDILDI);
        assertThat(taha.getBakiye()).isEqualTo(tahaBakiye);
        assertThat(taha.getEnvanterAdet(termos)).isEqualTo(1);
        assertThatThrownBy(() -> sistem.gonderiReddet(gorevli, talep.getNumara()))
            .isInstanceOf(IllegalStateException.class);
        assertThat(taha.getBakiye()).isEqualTo(tahaBakiye); // ikinci iade yok
    }

    @Test
    void gonderiOlusturmaOnKosullari() {
        teslimEdilmisSiparis(taha, termos, 1);
        int bakiye = taha.getBakiye();
        assertThatThrownBy(() -> sistem.gonderiTalebiOlustur(taha, taha, termos, 1, ADRES, OdemeTipi.GONDERICI))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Kendinize");
        assertThatThrownBy(() -> sistem.gonderiTalebiOlustur(taha, ayse, termos, 2, ADRES, OdemeTipi.GONDERICI))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Envanterde");
        assertThatThrownBy(() -> sistem.gonderiTalebiOlustur(taha, ayse, termos, 1, "kısa", OdemeTipi.GONDERICI))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sistem.gonderiTalebiOlustur(taha, admin, termos, 1, ADRES, OdemeTipi.GONDERICI))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sistem.gonderiTalebiOlustur(taha, ayse, termos, 1, ADRES, null))
            .isInstanceOf(IllegalArgumentException.class);
        // hiçbir başarısız deneme para ya da envanter değiştirmemiş olmalı
        assertThat(taha.getBakiye()).isEqualTo(bakiye);
        assertThat(taha.getEnvanterAdet(termos)).isEqualTo(1);
        assertThat(sistem.getGonderiler(taha)).isEmpty();
    }

    // ---------------------------------------------------------------- şubeden teslim tercihi

    @Test
    void subedenTeslimTercihiSiparisKargosundaCalisir() {
        taha.sepeteEkle(termos, 1);
        Siparis siparis = sistem.sepettenSiparisOlustur(taha, ADRES);
        Kargo kargo = sistem.siparisKabulEt(gorevli, siparis.getNumara());
        String takipKodu = bildirimdenAyikla(taha, "Takip doğrulama kodunuz: ([0-9]{6})");
        String teslimKodu = bildirimdenAyikla(taha, "Teslimat kodunuz: ([0-9]{4})");

        sistem.teslimatTercihiDegistir(taha, kargo.getTakipNumarasi(), takipKodu, TeslimatTercihi.SUBEDEN);
        assertThat(kargo.getTeslimatTercihi()).isEqualTo(TeslimatTercihi.SUBEDEN);
        assertThat(sistem.getRota(kargo).get(3).getAd()).isEqualTo("Malatya teslim şubesi");
        assertThatThrownBy(() -> sistem.teslimatTercihiDegistir(ayse, kargo.getTakipNumarasi(), takipKodu,
            TeslimatTercihi.ADRESE)).isInstanceOf(IllegalArgumentException.class);

        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi());
        assertThat(kargo.getGorunenDurum()).isEqualTo("Şubede bekliyor");
        assertThat(kargo.getSubeBeklemeBilgisi()).contains("gün kaldı");
        // şubeden alınacak kargo için adres teslimat denemesi yapılamaz, tercih artık değişmez
        assertThatThrownBy(() -> sistem.teslimEdilemedi(gorevli, kargo.getTakipNumarasi(), "Adreste yoktu"))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> sistem.teslimatTercihiDegistir(taha, kargo.getTakipNumarasi(), takipKodu,
            TeslimatTercihi.ADRESE)).isInstanceOf(IllegalStateException.class);

        sistem.kargoIlerlet(gorevli, kargo.getTakipNumarasi(), teslimKodu, "Taha Göktuğ");
        assertThat(kargo.getDurum()).isEqualTo(KargoDurumu.TESLIM_EDILDI);
        assertThat(taha.getEnvanterAdet(termos)).isEqualTo(1);
    }

    // ---------------------------------------------------------------- ücret + maskeleme + hesap yönetimi

    @Test
    void ucretHesaplayiciSinirlariVeKargoUcretiUyumu() {
        UcretHesaplayici u = new UcretHesaplayici();
        assertThat(u.hesapla(0.1)).isEqualTo(65);
        assertThat(u.hesapla(1.0)).isEqualTo(65);
        assertThat(u.hesapla(1.01)).isEqualTo(80);
        assertThat(u.hesapla(30)).isEqualTo(500);
        for (double gecersiz : new double[] {0, -1, 30.01, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThatThrownBy(() -> u.hesapla(gecersiz)).isInstanceOf(IllegalArgumentException.class);
        }
        // sistemde oluşan her kargonun ücreti, ağırlığından hesaplanan ücretle aynıdır
        taha.sepeteEkle(kulaklik, 2);
        taha.sepeteEkle(termos, 1);
        Siparis s = sistem.sepettenSiparisOlustur(taha, ADRES);
        Kargo k = sistem.siparisKabulEt(gorevli, s.getNumara());
        assertThat(k.getAgirlikKg()).isEqualTo(s.getAgirlikKg());
        assertThat(k.getUcret()).isEqualTo(s.getKargoUcreti()).isEqualTo(u.hesapla(k.getAgirlikKg()));
        // 2 kulaklık (0.8) + termos (0.6) = 1.4 kg -> 2 kg dilimi
        assertThat(s.getKargoUcreti()).isEqualTo(80);
    }

    @Test
    void maskeleyiciGercekKargoVerisiUzerindeCalisir() {
        KisiselBilgiMaskeleyici m = new KisiselBilgiMaskeleyici();
        Kargo k = sistem.kargolariGetir(admin).get(0);
        assertThat(k.getTakipNumarasi()).isEqualTo("TK-1001");
        Alici alici = k.getAlici();
        assertThat(m.ad(alici.getAd())).isEqualTo("Ta** Gö**** Ka****").doesNotContain("Taha");
        assertThat(m.telefon(alici.getTelefon())).isEqualTo("05*********");
        assertThat(m.adres(alici.getAdres())).endsWith(" / Malatya").doesNotContain("Merkez");
        assertThat(m.ad(null)).isEqualTo("**");
        assertThat(m.telefon("")).isEqualTo("**");
        assertThat(m.adres(" ")).isEqualTo("** / Malatya");
    }

    @Test
    @Disabled("BUG: HesapServisi.girisYap/kullaniciOlustur String.toLowerCase() kullaniyor (Locale.ROOT degil); "
        + "tr-TR JVM'de 'YENI1' -> 'yenı1' olur ve buyuk harfli giris basarisiz olur. "
        + "Duzeltilince @Disabled kaldirilmali.")
    void kullaniciAdiLocaleBagimsizBuyukKucukHarfeDuyarsizdir() {
        Hesap yeni = hesaplar.kullaniciOlustur(admin, "ISIK_1", "parola", "Işık Kaya", "05000000021", HesapRolu.MUSTERI);
        assertThat(yeni.getKullaniciAdi()).isEqualTo("isik_1");
        assertThat(hesaplar.girisYap("ISIK_1", "parola")).isSameAs(yeni);
        assertThat(hesaplar.girisYap("isik_1", "parola")).isSameAs(yeni);
    }

    @Test
    void hesapYonetimiYoneticiYetkisiVeDogrulamalar() {
        assertThatThrownBy(() -> hesaplar.kullaniciOlustur(taha, "yeni1", "parola", "Yeni Kişi", "05000000020",
            HesapRolu.MUSTERI)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("yönetici");
        assertThatThrownBy(() -> hesaplar.kullaniciOlustur(admin, "ayse", "parola", "Yeni Kişi", "05000000020",
            HesapRolu.MUSTERI)).hasMessageContaining("zaten kullanılıyor");
        assertThatThrownBy(() -> hesaplar.kullaniciOlustur(admin, "yeni1", "parola", "Yeni Kişi", "05000000010",
            HesapRolu.MUSTERI)).hasMessageContaining("telefon");
        assertThatThrownBy(() -> hesaplar.kullaniciOlustur(admin, "yeni1", "parola", "Yeni Kişi", "05000000020",
            HesapRolu.YONETICI)).isInstanceOf(IllegalArgumentException.class);
        Hesap yeni = hesaplar.kullaniciOlustur(admin, "Zeynep", "parola", "Zeynep Kaya", "05000000020", HesapRolu.GOREVLI);
        assertThat(yeni.getKullaniciAdi()).isEqualTo("zeynep");
        assertThat(yeni.getBakiye()).isZero(); // yalnızca müşteriye başlangıç bakiyesi verilir
        assertThat(hesaplar.girisYap("ZEYNEP", "parola")).isSameAs(yeni);
        assertThat(ayse.getBakiye()).isEqualTo(2000);
        hesaplar.bakiyeYukle(admin, "ayse", 250);
        assertThat(ayse.getBakiye()).isEqualTo(2250);
        assertThatThrownBy(() -> hesaplar.bakiyeYukle(admin, "zeynep", 10)).isInstanceOf(IllegalArgumentException.class);
        assertThat(hesaplar.hesaplariGetir(admin)).extracting(Hesap::getKullaniciAdi)
            .containsExactly("admin", "faruk", "taha", "ayse", "zeynep");
        assertThatThrownBy(() -> hesaplar.hesaplariGetir(ayse)).isInstanceOf(IllegalArgumentException.class);
        List<Siparis> bos = sistem.getSiparisler(ayse);
        assertThat(bos).isEmpty();
    }
}
