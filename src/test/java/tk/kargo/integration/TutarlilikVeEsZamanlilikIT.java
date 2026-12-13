package tk.kargo.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import tk.kargo.Hesap;
import tk.kargo.HesapRolu;
import tk.kargo.integration.Ortam.Istemci;
import tk.kargo.integration.Ortam.Yanit;

/** Eş zamanlı isteklerde cüzdan/sipariş/kargo tutarlılığı ve idempotency. */
@Timeout(value = 120, unit = TimeUnit.SECONDS)
class TutarlilikVeEsZamanlilikIT {
    private static final int IS_PARCACIGI = 24;
    private Ortam ortam;

    @BeforeEach
    void kur() throws Exception {
        ortam = new Ortam();
    }

    @AfterEach
    void durdur() {
        ortam.close();
    }

    /** Tüm görevleri bir bariyerde bekletip aynı anda başlatır; sonuçları sırayla döndürür. */
    private <T> List<T> ayniAndaCalistir(List<Callable<T>> isler) throws Exception {
        // her görev kendi iş parçacığında bariyerde beklediği için havuz görev sayısı kadar olmalı
        ExecutorService havuz = Executors.newFixedThreadPool(Math.max(IS_PARCACIGI, isler.size()));
        try {
            return ayniAndaCalistir(havuz, isler);
        } finally {
            havuz.shutdownNow();
        }
    }

    private <T> List<T> ayniAndaCalistir(ExecutorService havuz, List<Callable<T>> isler) throws Exception {
        CountDownLatch hazir = new CountDownLatch(isler.size());
        CountDownLatch basla = new CountDownLatch(1);
        List<Future<T>> sonuclar = new ArrayList<>();
        for (Callable<T> is : isler) {
            sonuclar.add(havuz.submit(() -> {
                hazir.countDown();
                basla.await();
                return is.call();
            }));
        }
        assertThat(hazir.await(30, TimeUnit.SECONDS)).isTrue();
        basla.countDown();
        List<T> cikti = new ArrayList<>();
        for (Future<T> f : sonuclar) cikti.add(f.get(90, TimeUnit.SECONDS));
        return cikti;
    }

    private static int kargoUcreti(int termosAdedi) {
        // 0.6 kg * adet, tam kilogramlara yukarı yuvarlama: ceil(6n / 10)
        return 50 + 15 * ((6 * termosAdedi + 9) / 10);
    }

    // ---------------------------------------------------------------- sepet + sipariş yarışı

    @Test
    void cokSayidaEsZamanliSepetVeSiparisIsleminde1BakiyeTutarliKalir() throws Exception {
        Hesap admin = ortam.hesaplar.girisYap("admin", "admin123");
        String[] musteriler = {"taha", "fakir1", "fakir2", "zengin1", "zengin2"};
        String[] parolalar = {"fenerbahçe1907", "pw1234", "pw1234", "pw1234", "pw1234"};
        int[] telefon = {0, 11, 12, 13, 14};
        for (int i = 1; i < musteriler.length; i++) {
            ortam.hesaplar.kullaniciOlustur(admin, musteriler[i], parolalar[i], "Test Kullanıcı",
                "050000000" + telefon[i], HesapRolu.MUSTERI);
        }
        ortam.hesaplar.bakiyeYukle(admin, "zengin1", 100_000);
        ortam.hesaplar.bakiyeYukle(admin, "zengin2", 100_000);
        int[] baslangic = new int[musteriler.length];
        for (int i = 0; i < musteriler.length; i++) {
            baslangic[i] = ortam.hesaplar.girisYap(musteriler[i], parolalar[i]).getBakiye();
        }

        int musteriBasinaIs = 6;
        int dongu = 3;
        AtomicInteger[] basariliEkleme = new AtomicInteger[musteriler.length];
        List<Callable<Set<Integer>>> isler = new ArrayList<>();
        for (int m = 0; m < musteriler.length; m++) {
            basariliEkleme[m] = new AtomicInteger();
            final int mi = m;
            for (int t = 0; t < musteriBasinaIs; t++) {
                isler.add(() -> {
                    Set<Integer> kodlar = new HashSet<>();
                    Istemci i = ortam.girisli(musteriler[mi], parolalar[mi]);
                    for (int d = 0; d < dongu; d++) {
                        Yanit ekle = i.post("/api/sepet", "urunId", "3", "adet", "1");
                        kodlar.add(ekle.kod);
                        if (ekle.kod == 201) basariliEkleme[mi].incrementAndGet();
                        kodlar.add(i.post("/api/siparis", "adres", Ortam.ADRES).kod);
                    }
                    return kodlar;
                });
            }
        }
        assertThat(isler.size()).isGreaterThanOrEqualTo(20);
        Set<Integer> tumKodlar = new HashSet<>();
        for (Set<Integer> s : ayniAndaCalistir(isler)) tumKodlar.addAll(s);
        // hiçbir istek sunucu hatasıyla (5xx) sonuçlanmamalı
        assertThat(tumKodlar).isSubsetOf(201, 400);

        Set<String> siparisNumaralari = new HashSet<>();
        int toplamSiparis = 0;
        for (int m = 0; m < musteriler.length; m++) {
            Istemci i = ortam.girisli(musteriler[m], parolalar[m]);
            JsonNode siparisler = i.get("/api/siparisler").json();
            int harcama = 0;
            int siparisteTermos = 0;
            for (JsonNode s : siparisler) {
                Matcher mt = Pattern.compile("Termos x([0-9]+)").matcher(s.get("ozet").asText());
                assertThat(mt.matches()).isTrue();
                int adet = Integer.parseInt(mt.group(1));
                siparisteTermos += adet;
                assertThat(s.get("urunTutari").asInt()).isEqualTo(399 * adet);
                assertThat(s.get("kargoUcreti").asInt()).isEqualTo(kargoUcreti(adet));
                assertThat(s.get("genelToplam").asInt()).isEqualTo(399 * adet + kargoUcreti(adet));
                harcama += s.get("genelToplam").asInt();
                assertThat(siparisNumaralari.add(s.get("numara").asText())).as("tekrar eden sipariş no").isTrue();
            }
            toplamSiparis += siparisler.size();
            JsonNode sepet = i.get("/api/sepet").json();
            int sepettekiTermos = sepet.get("kalemler").isEmpty() ? 0 : sepet.get("kalemler").get(0).get("adet").asInt();

            int bakiye = i.get("/api/ben").json().get("bakiye").asInt();
            String ad = musteriler[m];
            // toplam harcama = bakiye farkı
            assertThat(bakiye).as(ad + " bakiye").isEqualTo(baslangic[m] - harcama);
            assertThat(bakiye).as(ad + " negatif bakiye olmamali").isGreaterThanOrEqualTo(0);
            // eklenen her ürün ya siparişte ya da sepette
            assertThat(siparisteTermos + sepettekiTermos).as(ad + " ürün korunumu")
                .isEqualTo(basariliEkleme[m].get());
            // cüzdan hareketleri toplamı bakiyeyi verir
            int hareketToplami = 0;
            for (JsonNode h : i.get("/api/cuzdan").json().get("hareketler")) hareketToplami += h.get("tutar").asInt();
            assertThat(hareketToplami).as(ad + " hareket toplamı").isEqualTo(bakiye);
            // başarısız siparişlerde para düşmemiş: hareket sayısı 1 (yükleme) + siparişler (+1 zengin yükleme)
            int beklenenHareket = 1 + siparisler.size() + (ad.startsWith("zengin") ? 1 : 0);
            assertThat(i.get("/api/cuzdan").json().get("hareketler")).as(ad + " hareket sayısı")
                .hasSize(beklenenHareket);
        }
        assertThat(toplamSiparis).isGreaterThan(0);
        // sipariş numaraları boşluksuz ardışık: başarısız denemeler sayaç tüketmez
        for (int n = 101; n < 101 + toplamSiparis; n++) {
            assertThat(siparisNumaralari).contains("S-" + n);
        }
        assertThat(ortam.gorevli().get("/api/gorevli/siparisler").json()).hasSize(toplamSiparis);
    }

    @Test
    void ayniSepetiAyniAndaSiparisEdenIstekIcinYalnizBiriBasarilidir() throws Exception {
        Istemci taha = ortam.taha();
        taha.post("/api/sepet", "urunId", "1", "adet", "1");
        taha.post("/api/sepet", "urunId", "2", "adet", "1");
        List<Callable<Integer>> isler = new ArrayList<>();
        for (int t = 0; t < IS_PARCACIGI; t++) {
            isler.add(() -> ortam.taha().post("/api/siparis", "adres", Ortam.ADRES).kod);
        }
        List<Integer> kodlar = ayniAndaCalistir(isler);
        assertThat(kodlar.stream().filter(k -> k == 201).count()).isEqualTo(1);
        assertThat(kodlar.stream().filter(k -> k == 400).count()).isEqualTo(IS_PARCACIGI - 1);
        assertThat(taha.get("/api/siparisler").json()).hasSize(1);
        assertThat(taha.get("/api/ben").json().get("bakiye").asInt()).isEqualTo(2500 - 1528);
    }

    @Test
    void esZamanliBakiyeYuklemelerinToplamiTamKorunur() throws Exception {
        List<Callable<Integer>> isler = new ArrayList<>();
        for (int t = 0; t < IS_PARCACIGI; t++) {
            isler.add(() -> ortam.admin().post("/api/yonetici/bakiye", "kullaniciAdi", "taha", "tutar", "10").kod);
        }
        assertThat(ayniAndaCalistir(isler)).containsOnly(200);
        Istemci taha = ortam.taha();
        assertThat(taha.get("/api/ben").json().get("bakiye").asInt()).isEqualTo(2500 + 10 * IS_PARCACIGI);
        assertThat(taha.get("/api/cuzdan").json().get("hareketler")).hasSize(1 + IS_PARCACIGI);
    }

    // ---------------------------------------------------------------- kabul/red yarışları

    @Test
    void ayniSiparisAyniAndaKabulEdilinceBiriBasariliDigerleri409Doner() throws Exception {
        Istemci taha = ortam.taha();
        taha.post("/api/sepet", "urunId", "3", "adet", "1");
        String no = taha.post("/api/siparis", "adres", Ortam.ADRES).json().get("numara").asText();

        List<Callable<Integer>> isler = new ArrayList<>();
        for (int t = 0; t < IS_PARCACIGI; t++) {
            isler.add(() -> ortam.gorevli().post("/api/gorevli/siparisler/" + no + "/kabul").kod);
        }
        List<Integer> kodlar = ayniAndaCalistir(isler);
        assertThat(kodlar.stream().filter(k -> k == 200).count()).isEqualTo(1);
        assertThat(kodlar.stream().filter(k -> k == 409).count()).isEqualTo(IS_PARCACIGI - 1);

        assertThat(ortam.gorevli().get("/api/gorevli/kargolar").json()).hasSize(3); // 2 hazır + 1
        JsonNode siparis = taha.get("/api/siparisler").json().get(0);
        assertThat(siparis.get("durum").asText()).isEqualTo("KABUL_EDILDI");
        assertThat(taha.get("/api/kargolarim").json()).hasSize(2);
        long kabulBildirimi = 0;
        for (JsonNode b : taha.get("/api/bildirimler").json()) {
            if (b.get("mesaj").asText().contains(no + " kabul edildi")) kabulBildirimi++;
        }
        assertThat(kabulBildirimi).isEqualTo(1);
    }

    @Test
    void kabulVeRedYarisindaTekKarar() throws Exception {
        Hesap tahaHesap = ortam.hesaplar.girisYap("taha", "fenerbahçe1907");
        Istemci taha = ortam.taha();
        int odenen = 0;
        List<String> numaralar = new ArrayList<>();
        for (int n = 0; n < 5; n++) {
            taha.post("/api/sepet", "urunId", "3", "adet", "1");
            numaralar.add(taha.post("/api/siparis", "adres", Ortam.ADRES).json().get("numara").asText());
            odenen += 464;
        }
        assertThat(tahaHesap.getBakiye()).isEqualTo(2500 - odenen);

        List<Callable<int[]>> isler = new ArrayList<>();
        for (int n = 0; n < numaralar.size(); n++) {
            String no = numaralar.get(n);
            final int sira = n;
            for (int t = 0; t < 8; t++) {
                isler.add(() -> new int[] {sira, 1, ortam.gorevli().post("/api/gorevli/siparisler/" + no + "/kabul").kod});
                isler.add(() -> new int[] {sira, 2, ortam.gorevli().post("/api/gorevli/siparisler/" + no + "/red").kod});
            }
        }
        List<int[]> sonuc = ayniAndaCalistir(isler);
        int iadeEdilen = 0;
        int kabulSayisi = 0;
        for (int n = 0; n < numaralar.size(); n++) {
            final int sira = n;
            List<int[]> bu = sonuc.stream().filter(r -> r[0] == sira).toList();
            List<int[]> basarili = bu.stream().filter(r -> r[2] == 200).toList();
            assertThat(basarili).as(numaralar.get(n) + " tek karar").hasSize(1);
            assertThat(bu.stream().filter(r -> r[2] == 409).count()).isEqualTo(bu.size() - 1);
            if (basarili.get(0)[1] == 2) iadeEdilen += 464;
            else kabulSayisi++;
        }
        // para korunumu: yalnızca reddedilen siparişlerin tutarı bir kez iade edilmiş olmalı
        assertThat(tahaHesap.getBakiye()).isEqualTo(2500 - odenen + iadeEdilen);
        assertThat(ortam.gorevli().get("/api/gorevli/kargolar").json()).hasSize(2 + kabulSayisi);
        int kabulDurumu = 0;
        int redDurumu = 0;
        for (JsonNode s : taha.get("/api/siparisler").json()) {
            if (s.get("durum").asText().equals("KABUL_EDILDI")) kabulDurumu++;
            else if (s.get("durum").asText().equals("REDDEDILDI")) redDurumu++;
        }
        assertThat(kabulDurumu).isEqualTo(kabulSayisi);
        assertThat(redDurumu).isEqualTo(5 - kabulSayisi);
    }

    @Test
    void ayniKargoAyniAndaIlerletilinceToplamAdimSayisiTutarlidir() throws Exception {
        Istemci taha = ortam.taha();
        taha.post("/api/sepet", "urunId", "3", "adet", "1");
        String no = taha.post("/api/siparis", "adres", Ortam.ADRES).json().get("numara").asText();
        String kargo = ortam.gorevli().post("/api/gorevli/siparisler/" + no + "/kabul").json()
            .get("takipNumarasi").asText();

        // KABUL -> TRANSFER -> DAĞITIM: teslim kodsuz 24 eşzamanlı çağrıdan yalnızca 2'si 200 olabilir
        List<Callable<Integer>> isler = new ArrayList<>();
        for (int t = 0; t < IS_PARCACIGI; t++) {
            isler.add(() -> ortam.gorevli().post("/api/gorevli/kargolar/" + kargo + "/ilerlet").kod);
        }
        List<Integer> kodlar = ayniAndaCalistir(isler);
        assertThat(kodlar.stream().filter(k -> k == 200).count()).isEqualTo(2);
        assertThat(kodlar.stream().filter(k -> k == 400).count()).isEqualTo(IS_PARCACIGI - 2);
        String kod = ortam.istemci().get("/api/takip/" + kargo + "?kod=" + dogrulamaKodu(taha, kargo)).json()
            .get("durum").asText();
        assertThat(kod).isEqualTo("DAGITIMDA");
    }

    // ---------------------------------------------------------------- oturum idempotency

    @Test
    void ayniCerezleEsZamanliTekrarlananCikisIdempotenttir() throws Exception {
        Istemci paylasilan = ortam.taha();
        assertThat(paylasilan.get("/api/ben").kod).isEqualTo(200);
        List<Callable<Integer>> isler = new ArrayList<>();
        for (int t = 0; t < IS_PARCACIGI; t++) isler.add(() -> paylasilan.post("/api/cikis").kod);
        assertThat(ayniAndaCalistir(isler)).containsOnly(200);
        assertThat(paylasilan.get("/api/ben").kod).isEqualTo(401);
        assertThat(paylasilan.post("/api/cikis").kod).isEqualTo(200);
    }

    @Test
    void esZamanliGirislerBagimsizOturumlarUretir() throws Exception {
        List<Callable<Integer>> isler = new ArrayList<>();
        for (int t = 0; t < IS_PARCACIGI; t++) {
            isler.add(() -> {
                Istemci i = ortam.taha();
                int ben = i.get("/api/ben").kod;
                i.post("/api/cikis");
                return ben * 1000 + i.get("/api/ben").kod;
            });
        }
        assertThat(ayniAndaCalistir(isler)).containsOnly(200_401);
    }

    private static String dogrulamaKodu(Istemci musteri, String kargoNo) throws Exception {
        for (JsonNode k : musteri.get("/api/kargolarim").json()) {
            if (k.get("takipNumarasi").asText().equals(kargoNo)) return k.get("takipKodu").asText();
        }
        throw new AssertionError(kargoNo);
    }
}
