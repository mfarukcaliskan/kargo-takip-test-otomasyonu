package tk.kargo.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Çevrimdışı mod: LLM olmadan çalışan, elle yazılmış senaryo kataloğu (sınır değer, yetki, gizlilik).
 * Her senaryo bir gereksinim maddesine bağlıdır. Her koşuda aynı senaryolar döner.
 * Gereksinim dosyasında bulunmayan bir maddenin senaryoları üretilmez.
 */
public class KuralTabanliUretici implements SenaryoUretici {
    static final String ADRES = "Malatya Battalgazi Merkez Mahallesi Cumhuriyet Caddesi No 12 Daire 3";

    @Override
    public String mod() {
        return "CEVRIMDISI";
    }

    @Override
    public Uretim uret(List<Gereksinim> gereksinimler) {
        Set<String> bilinen = gereksinimler.stream().map(Gereksinim::id).collect(Collectors.toSet());
        List<Senaryo> hepsi = new ArrayList<>();
        for (Senaryo s : tumSenaryolar()) {
            if (bilinen.contains(s.gereksinim())) hepsi.add(s);
        }
        List<String> notlar = new ArrayList<>();
        notlar.add("Kural tabanlı senaryolar (sınır değer, yetki matrisi, gizlilik) elle yazıldı; her biri bir "
            + "gereksinim maddesine bağlı. LLM kullanılmadı.");
        return new Uretim(mod(), hepsi, List.of(), notlar);
    }

    /** Ajanın HTTP ile doğrulayamadığı (konsol/dosya tabanlı) gereksinimler. */
    public static Set<String> httpIleDogrulanamayanlar() {
        return Set.of("FR-24", "FR-25", "FR-26");
    }

    // ------------------------------------------------------------------ senaryo kataloğu

    private static List<Senaryo> tumSenaryolar() {
        List<Senaryo> l = new ArrayList<>();

        // FR-01 ücret kuralı: sınır değerler (ağırlık -> ücret)
        l.add(s("UCRET-01", "FR-01", "0,4 kg sepet: ilk kg için 65 TL", "taha",
            ekle(1, 1).build(),
            sepet().alan("/agirlikKg", "0.4").alan("/kargoUcreti", "65").alan("/genelToplam", "864").build()));
        l.add(s("UCRET-02", "FR-01", "Tam 1,0 kg sınırı hâlâ 65 TL (Kulaklık 0,4 + Termos 0,6)", "taha",
            ekle(1, 1).build(), ekle(3, 1).build(),
            sepet().alan("/agirlikKg", "1.0").alan("/kargoUcreti", "65").build()));
        l.add(s("UCRET-03", "FR-01", "1,4 kg: sınırı aşınca ikinci kg için 80 TL", "taha",
            ekle(1, 1).build(), ekle(3, 1).build(), ekle(1, 1).build(),
            sepet().alan("/kargoUcreti", "80").build()));
        l.add(s("UCRET-04", "FR-01", "1,6 kg (2 sırt çantası) için 80 TL; genel toplam ürün + kargo", "taha",
            ekle(2, 2).build(),
            sepet().alan("/urunTutari", "1298").alan("/kargoUcreti", "80").alan("/genelToplam", "1378").build()));

        // FR-02 ağırlık sınırı (0-30 kg): tam sınır kabul, aşım istemci hatası
        l.add(s("AGIRLIK-01", "FR-02", "Sepet ağırlığı tam 30 kg kabul edilir; 30 kg aşımı 400 ile reddedilir", "taha",
            ekle(2, 20).build(), ekle(3, 20).alan("/agirlikKg", "28.0").build(),
            ekle(1, 5).alan("/agirlikKg", "30.0").alan("/kargoUcreti", "500").build(),
            new B("POST", "/api/sepet", 400).form("urunId", "1").form("adet", "1").alan("/hata", "~30").build(),
            sepet().alan("/agirlikKg", "30.0").build()));
        l.add(s("AGIRLIK-02", "FR-02", "Tek üründe adet üst sınırı aşılınca sunucu hatası değil 400 döner", "taha",
            new B("POST", "/api/sepet", 400).form("urunId", "2").form("adet", "21").alan("/hata", "~20").build(),
            sepet().alan("/kalemler/0", "!").alan("/kargoUcreti", "0").build()));

        // FR-03 boş sepet
        l.add(s("SEPET-BOS-01", "FR-03", "Boş sepetle sipariş reddedilir", "taha",
            siparis(400).alan("/hata", "Sepetiniz boş.").build(),
            new B("GET", "/api/siparisler", 200).alan("/0", "!").build()));

        // FR-04 bakiye
        l.add(s("BAKIYE-01", "FR-04", "Yetersiz bakiyede sipariş oluşmaz ve bakiye değişmez", "taha",
            ekle(1, 4).build(), siparis(400).alan("/hata", "~Yetersiz bakiye").build(),
            new B("GET", "/api/cuzdan", 200).alan("/bakiye", "2500").build(),
            new B("GET", "/api/siparisler", 200).alan("/0", "!").build()));
        l.add(s("BAKIYE-02", "FR-04", "Başarılı siparişte ürün + kargo cüzdandan düşer (399 + 65)", "taha",
            ekle(3, 1).build(),
            siparis(201).alan("/genelToplam", "464").alan("/durum", "BEKLIYOR").build(),
            new B("GET", "/api/cuzdan", 200).alan("/bakiye", "2036").build()));

        // FR-05 sepet
        l.add(s("SEPET-01", "FR-05", "Sepete ekleme 201 döner ve toplamları gösterir", "taha",
            ekle(1, 2).alan("/urunTutari", "1598").alan("/genelToplam", "1663").build()));
        l.add(s("SEPET-02", "FR-05", "Sepetten ürün çıkarılabilir", "taha",
            ekle(1, 1).build(),
            new B("DELETE", "/api/sepet/1", 200).alan("/kalemler/0", "!").build()));
        l.add(s("SEPET-03", "FR-05", "Olmayan ürün (id 99) sepete eklenemez", "taha",
            new B("POST", "/api/sepet", 400).form("urunId", "99").form("adet", "1").alan("/hata", "*").build()));
        l.add(s("SEPET-04", "FR-05", "Geçersiz adet (0, -3, abc) reddedilir, 5xx dönmez", "taha",
            new B("POST", "/api/sepet", 400).form("urunId", "1").form("adet", "0").build(),
            new B("POST", "/api/sepet", 400).form("urunId", "1").form("adet", "-3").build(),
            new B("POST", "/api/sepet", 400).form("urunId", "1").form("adet", "abc").build()));

        // FR-06 adres
        l.add(s("ADRES-01", "FR-06", "Kısa adresle sipariş reddedilir; ödeme alınmaz", "taha",
            ekle(3, 1).build(),
            new B("POST", "/api/siparis", 400).form("adres", "Malatya").alan("/hata", "*").build(),
            new B("GET", "/api/cuzdan", 200).alan("/bakiye", "2500").build()));

        // FR-07 ürünler
        l.add(s("URUN-01", "FR-07", "Ürün listesi girişsiz görülür", "anonim",
            new B("GET", "/api/urunler", 200).alan("/0/ad", "*").alan("/2/id", "3").alan("/3", "!").build()));
        l.add(s("URUN-02", "FR-07", "Ürün araması adla filtreler", "anonim",
            new B("GET", "/api/urunler?ara=Termos", 200).alan("/0/ad", "Termos").alan("/1", "!").build(),
            new B("GET", "/api/urunler?ara=olmayan-urun-xyz", 200).alan("/0", "!").build()));

        // FR-08 giriş
        l.add(s("GIRIS-01", "FR-08", "Doğru bilgilerle giriş (Türkçe karakterli parola dahil)", "anonim",
            new B("POST", "/api/giris", 200).form("kullaniciAdi", "taha").form("parola", "fenerbahçe1907")
                .alan("/rol", "MUSTERI").alan("/kullaniciAdi", "taha").yasak("fenerbah").build(),
            new B("POST", "/api/giris", 200).form("kullaniciAdi", "faruk").form("parola", "weghkraldır")
                .alan("/rol", "GOREVLI").build(),
            new B("POST", "/api/giris", 200).form("kullaniciAdi", "admin").form("parola", "admin123")
                .alan("/rol", "YONETICI").yasak("admin123").build()));
        l.add(s("GIRIS-02", "FR-08", "Hatalı parola ve olmayan kullanıcı aynı genel mesajı alır", "anonim",
            new B("POST", "/api/giris", 400).form("kullaniciAdi", "taha").form("parola", "yanlis")
                .alan("/hata", "Kullanıcı adı veya parola hatalı.").build(),
            new B("POST", "/api/giris", 400).form("kullaniciAdi", "kimse").form("parola", "yanlis")
                .alan("/hata", "Kullanıcı adı veya parola hatalı.").build(),
            new B("POST", "/api/giris", 400).alan("/hata", "*").build()));

        // FR-09 oturum
        l.add(s("OTURUM-01", "FR-09", "Girişli kullanıcı kendi hesabını görür; girişsiz 401 alır", "taha",
            new B("GET", "/api/ben", 200).alan("/kullaniciAdi", "taha").alan("/rol", "MUSTERI")
                .alan("/bakiye", "2500").build(),
            new B("GET", "/api/ben", 401).oturum("anonim").alan("/hata", "*").build()));
        l.add(s("OTURUM-02", "FR-09", "Çıkıştan sonra eski oturum çerezi geçersizdir", "taha",
            new B("GET", "/api/ben", 200).build(),
            new B("POST", "/api/cikis", 200).build(),
            new B("GET", "/api/ben", 401).build()));

        // FR-10 rol / yetki matrisi
        l.add(s("YETKI-01", "FR-10", "Girişsiz kullanıcı korumalı uçlarda 401 alır", "anonim",
            new B("GET", "/api/sepet", 401).build(),
            new B("GET", "/api/cuzdan", 401).build(),
            new B("GET", "/api/siparisler", 401).build(),
            new B("GET", "/api/gorevli/kargolar", 401).build(),
            new B("POST", "/api/yonetici/bakiye", 401).form("kullaniciAdi", "taha").form("tutar", "100").build()));
        l.add(s("YETKI-02", "FR-10", "Müşteri görevli ve yönetici uçlarına giremez (403)", "taha",
            new B("GET", "/api/gorevli/kargolar", 403).build(),
            new B("GET", "/api/gorevli/siparisler", 403).build(),
            new B("POST", "/api/gorevli/kargolar/TK-1001/ilerlet", 403).build(),
            new B("POST", "/api/yonetici/bakiye", 403).form("kullaniciAdi", "taha").form("tutar", "100").build(),
            new B("GET", "/api/cuzdan", 200).alan("/bakiye", "2500").build()));
        l.add(s("YETKI-03", "FR-10", "Görevli müşteri uçlarına ve bakiye yüklemeye giremez (403)", "faruk",
            new B("GET", "/api/sepet", 403).build(),
            new B("GET", "/api/cuzdan", 403).build(),
            new B("POST", "/api/siparis", 403).form("adres", ADRES).build(),
            new B("POST", "/api/yonetici/bakiye", 403).form("kullaniciAdi", "taha").form("tutar", "100").build(),
            new B("GET", "/api/gorevli/kargolar", 200).alan("/0/takipNumarasi", "TK-1001").build()));
        l.add(s("YETKI-04", "FR-10", "Yönetici görevli uçlarını kullanır ama müşteri sepetini kullanamaz", "admin",
            new B("GET", "/api/gorevli/kargolar", 200).build(),
            new B("GET", "/api/sepet", 403).build()));

        // FR-11 bakiye yükleme
        l.add(s("BAKIYE-YUKLE-01", "FR-11", "Yönetici müşteriye bakiye yükler; müşteri yeni bakiyeyi görür", "admin",
            new B("POST", "/api/yonetici/bakiye", 200).form("kullaniciAdi", "taha").form("tutar", "500").build(),
            new B("GET", "/api/cuzdan", 200).oturum("taha").alan("/bakiye", "3000").build()));
        l.add(s("BAKIYE-YUKLE-02", "FR-11", "Negatif, sayısal olmayan tutar veya olmayan kullanıcı kabul edilmez", "admin",
            new B("POST", "/api/yonetici/bakiye", 400).form("kullaniciAdi", "taha").form("tutar", "-500").build(),
            new B("POST", "/api/yonetici/bakiye", 400).form("kullaniciAdi", "taha").form("tutar", "abc").build(),
            new B("POST", "/api/yonetici/bakiye", 400).form("kullaniciAdi", "yok-kisi").form("tutar", "10").build(),
            new B("GET", "/api/cuzdan", 200).oturum("taha").alan("/bakiye", "2500").build()));

        // FR-12 cüzdan
        l.add(s("CUZDAN-01", "FR-12", "Taha 2500 TL bakiyeyle başlar ve hareket listesi görünür", "taha",
            new B("GET", "/api/cuzdan", 200).alan("/bakiye", "2500").alan("/hareketler/0/tutar", "2500").build()));

        // FR-13 / FR-14 sipariş akışı
        l.add(s("SIPARIS-01", "FR-13", "Görevli siparişi kabul edince takip numaralı kargo oluşur", "taha",
            ekle(3, 1).build(), siparis(201).alan("/numara", "S-101").build(),
            new B("GET", "/api/gorevli/siparisler", 200).oturum("faruk").alan("/0/numara", "S-101").build(),
            new B("POST", "/api/gorevli/siparisler/S-101/kabul", 200).oturum("faruk")
                .alan("/takipNumarasi", "~TK-").build(),
            new B("GET", "/api/siparisler", 200).alan("/0/durum", "KABUL_EDILDI").alan("/0/takipNumarasi", "~TK-").build(),
            new B("GET", "/api/kargolarim", 200).alan("/1/takipNumarasi", "~TK-").build()));
        l.add(s("SIPARIS-02", "FR-14", "Reddedilen siparişin tutarı cüzdana iade edilir", "taha",
            ekle(3, 1).build(), siparis(201).build(),
            new B("GET", "/api/cuzdan", 200).alan("/bakiye", "2036").build(),
            new B("POST", "/api/gorevli/siparisler/S-101/red", 200).oturum("faruk").build(),
            new B("GET", "/api/cuzdan", 200).alan("/bakiye", "2500").build(),
            new B("GET", "/api/siparisler", 200).alan("/0/durum", "REDDEDILDI").build()));

        // FR-15 teslimat kodu
        l.add(s("TESLIM-01", "FR-15", "Dağıtımdaki kargo yanlış/boş kodla teslim edilmez; doğru kod teslim eder", "faruk",
            new B("POST", "/api/gorevli/kargolar/TK-1001/ilerlet", 200).alan("/durum", "DAGITIMDA").build(),
            new B("POST", "/api/gorevli/kargolar/TK-1001/ilerlet", 400).form("teslimKodu", "0000")
                .alan("/hata", "*").build(),
            new B("POST", "/api/gorevli/kargolar/TK-1001/ilerlet", 400).alan("/hata", "*").build(),
            new B("GET", "/api/gorevli/kargolar", 200).alan("/0/durum", "DAGITIMDA").build(),
            new B("POST", "/api/gorevli/kargolar/TK-1001/ilerlet", 200).form("teslimKodu", "1234")
                .form("teslimAlan", "Taha").alan("/durum", "TESLIM_EDILDI").alan("/teslimAlan", "Taha").build()));

        // FR-16 geçersiz işlemler
        l.add(s("DURUM-01", "FR-16", "Olmayan sipariş/kargo üzerinde işlem 4xx döner, 5xx dönmez", "faruk",
            new B("POST", "/api/gorevli/siparisler/S-99999/kabul", 400).alan("/hata", "*").build(),
            new B("POST", "/api/gorevli/siparisler/S-99999/red", 400).alan("/hata", "*").build(),
            new B("POST", "/api/gorevli/kargolar/TK-99999/ilerlet", 400).alan("/hata", "*").build(),
            new B("POST", "/api/gorevli/kargolar/TK-99999/basarisiz", 400).form("neden", "x").alan("/hata", "*").build()));
        l.add(s("DURUM-02", "FR-16", "Aynı siparişi ikinci kez kabul etmek çakışma (409) döner", "taha",
            ekle(3, 1).build(), siparis(201).build(),
            new B("POST", "/api/gorevli/siparisler/S-101/kabul", 200).oturum("faruk").build(),
            new B("POST", "/api/gorevli/siparisler/S-101/kabul", 409).oturum("faruk").alan("/hata", "*").build(),
            new B("POST", "/api/gorevli/siparisler/S-101/red", 409).oturum("faruk").alan("/hata", "*").build()));

        // FR-17 / FR-18 girişsiz takip: kod ve maskeleme
        l.add(s("TAKIP-01", "FR-17", "Yanlış/eksik doğrulama kodu veya bilinmeyen numara ayrıntı göstermez", "anonim",
            new B("GET", "/api/takip/TK-1001?kod=000000", 404).alan("/hata", "*").yasak("Kulaklık").yasak("DAGITIMDA").build(),
            new B("GET", "/api/takip/TK-1001", 404).alan("/hata", "*").yasak("Kulaklık").build(),
            new B("GET", "/api/takip/TK-99999?kod=123456", 404).alan("/hata", "*").build(),
            new B("GET", "/api/takip/tk-1001?kod=%20", 404).build()));
        l.add(s("TAKIP-02", "FR-18", "Doğru kodla takipte kişisel veriler maskelenir; teslim kodu sızmaz", "taha",
            new B("GET", "/api/kargolarim", 200).alan("/0/takipNumarasi", "TK-1001")
                .yakala("kod", "/0/takipKodu").build(),
            new B("GET", "/api/takip/TK-1001?kod={kod}", 200).oturum("anonim")
                .alan("/takipNumarasi", "TK-1001").alan("/alici", "!~Karaca")
                .alan("/aliciTelefon", "!~05000000001").alan("/teslimKodu", "!")
                .yasak("05000000001").yasak("Karaca").yasak("1234").yasak("teslimKodu").yasak("takipKodu").build()));

        // FR-19 müşteri yalnızca kendi kargoları
        l.add(s("KARGOLARIM-01", "FR-19", "Müşteri yalnızca kendi kargolarını görür; takip kodu kendisine gösterilir", "taha",
            new B("GET", "/api/kargolarim", 200).alan("/0/takipNumarasi", "TK-1001").alan("/0/takipKodu", "*")
                .alan("/1", "!").yasak("TK-1002").yasak("Mehmet").build()));

        // FR-20 hareket geçmişi
        l.add(s("TAKIP-03", "FR-20", "Takip ayrıntısı hareket geçmişi, konum ve tahmini teslimi içerir", "taha",
            new B("GET", "/api/kargolarim", 200).yakala("kod", "/0/takipKodu").build(),
            new B("GET", "/api/takip/TK-1001?kod={kod}", 200).oturum("anonim")
                .alan("/hareketler/0/zaman", "*").alan("/hareketler/0/konum", "*")
                .alan("/hareketler/1/durum", "*").alan("/tahminiTeslimat", "*").build()));

        // FR-21 sağlık
        l.add(s("SAGLIK-01", "FR-21", "Sağlık ucu girişsiz 200 UP döner", "anonim",
            new B("GET", "/api/saglik", 200).alan("/durum", "UP").alan("/uygulama", "tk-kargo")
                .alan("@Content-Type", "~application/json").build()));

        // FR-22 yöntem / bulunamadı
        l.add(s("YONTEM-01", "FR-22", "Desteklenmeyen yöntem 405 ve Allow başlığı döner", "anonim",
            new B("POST", "/api/saglik", 405).alan("@Allow", "~GET").build(),
            new B("GET", "/api/giris", 405).alan("@Allow", "~POST").build(),
            new B("DELETE", "/api/urunler", 405).alan("@Allow", "~GET").build()));
        l.add(s("YONTEM-02", "FR-22", "Bilinmeyen adresler 404 döner; ana sayfa sunulur", "anonim",
            new B("GET", "/api/yok-boyle-bir-uc", 404).alan("/hata", "*").build(),
            new B("GET", "/olmayan-sayfa.html", 404).build(),
            new B("GET", "/", 200).alan("@Content-Type", "~text/html").build()));

        // FR-23 sağlamlık / sızıntı
        l.add(s("SAGLAMLIK-01", "FR-23", "Bozuk girdiler yığın izi sızdırmaz ve 5xx üretmez", "anonim",
            new B("POST", "/api/giris", 400).form("kullaniciAdi", "' OR '1'='1").form("parola", "' OR '1'='1")
                .alan("/hata", "*").build(),
            new B("POST", "/api/giris", 400).form("kullaniciAdi", "A".repeat(5000)).form("parola", "x").build(),
            new B("GET", "/api/takip/%00?kod=1", 404).build(),
            new B("GET", "/%2e%2e%2f%2e%2e%2fpom.xml", 404).yasak("<project").build(),
            new B("GET", "/api/urunler?ara=%FF%FE%00", 200).build()));
        l.add(s("SAGLAMLIK-02", "FR-23", "Aşırı büyük sayısal girdiler istemci hatası döner", "taha",
            new B("DELETE", "/api/sepet/99999999999999999999", 400).alan("/hata", "*").build(),
            new B("POST", "/api/sepet", 400).form("urunId", "1").form("adet", "99999999999999999999").build(),
            new B("POST", "/api/sepet", 400).form("urunId", "1").form("adet", "2147483647")
                .alan("/hata", "*").build()));

        return l;
    }

    // ------------------------------------------------------------------ küçük DSL

    private static Senaryo s(String id, String gereksinim, String baslik, String oturum, Senaryo.Adim... adimlar) {
        return new Senaryo(id, baslik, gereksinim, oturum, List.of(adimlar), "cevrimdisi");
    }

    private static B ekle(int urunId, int adet) {
        return new B("POST", "/api/sepet", 201).form("urunId", String.valueOf(urunId)).form("adet", String.valueOf(adet));
    }

    private static B sepet() {
        return new B("GET", "/api/sepet", 200);
    }

    private static B siparis(int kod) {
        return new B("POST", "/api/siparis", kod).form("adres", ADRES);
    }

    /** Adım oluşturucu. */
    static final class B {
        private final String yontem;
        private final String yol;
        private int kod;
        private final Map<String, String> govde = new LinkedHashMap<>();
        private final Map<String, String> alanlar = new LinkedHashMap<>();
        private final Map<String, String> yakala = new LinkedHashMap<>();
        private final List<String> yasakli = new ArrayList<>();
        private String oturum = "";

        B(String yontem, String yol, int kod) {
            this.yontem = yontem;
            this.yol = yol;
            this.kod = kod;
        }

        B form(String k, String v) {
            govde.put(k, v);
            return this;
        }

        B alan(String k, String v) {
            alanlar.put(k, v);
            return this;
        }

        B yakala(String ad, String isaretci) {
            yakala.put(ad, isaretci);
            return this;
        }

        B yasak(String metin) {
            yasakli.add(metin);
            return this;
        }

        B oturum(String o) {
            this.oturum = o;
            return this;
        }

        B beklenenKod(int k) {
            this.kod = k;
            return this;
        }

        Senaryo.Adim build() {
            return new Senaryo.Adim(yontem, yol, govde, kod, alanlar, yakala, yasakli, oturum);
        }
    }
}
