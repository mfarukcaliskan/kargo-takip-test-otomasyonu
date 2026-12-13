package tk.kargo;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Kargo sisteminin web katmanı: JSON API + tek sayfalık arayüz.
 * Yalnızca JDK içindeki HttpServer kullanılır; ek bağımlılık yoktur.
 *
 * Durum kodları: 200/201 başarı, 400 geçersiz girdi, 401 giriş gerekli, 403 yetki yok,
 * 404 bulunamadı, 405 yöntem desteklenmiyor (Allow başlığıyla), 409 durum çakışması.
 */
public class WebSunucu {
    static final String OTURUM_CEREZI = "TKOTURUM";

    private record Rota(Pattern desen, String yontem, Isleyici isleyici) {}

    @FunctionalInterface
    private interface Isleyici {
        Yanit calistir(Istek istek) throws Exception;
    }

    private record Yanit(int kod, Object govde) {}

    private static final class Istek {
        final HttpExchange ex;
        final Matcher yol;
        final Map<String, String> parametre;
        final Hesap hesap;

        Istek(HttpExchange ex, Matcher yol, Map<String, String> parametre, Hesap hesap) {
            this.ex = ex;
            this.yol = yol;
            this.parametre = parametre;
            this.hesap = hesap;
        }

        String p(String ad) {
            return parametre.getOrDefault(ad, "");
        }
    }

    /** Oturum kapsamında yetki hatası. */
    private static final class YetkiHatasi extends RuntimeException {
        final int kod;

        YetkiHatasi(int kod, String mesaj) {
            super(mesaj);
            this.kod = kod;
        }
    }

    private final KargoSistemi sistem;
    private final HesapServisi hesaplar;
    private final Object kilit = new Object();
    private final Map<String, Hesap> oturumlar = new HashMap<>();
    private final List<Rota> rotalar = new ArrayList<>();
    private final SecureRandom rastgele = new SecureRandom();
    private HttpServer sunucu;

    public WebSunucu(KargoSistemi sistem, HesapServisi hesaplar) {
        this.sistem = sistem;
        this.hesaplar = hesaplar;
        rotalariKur();
    }

    /** 0 verilirse boş bir port seçilir. Gerçek portu döndürür. */
    public int baslat(int port) throws IOException {
        return baslat("127.0.0.1", port);
    }

    /** Belirtilen adrese bağlanır (konteynerde dışarıdan erişim için "0.0.0.0"). */
    public int baslat(String adres, int port) throws IOException {
        sunucu = HttpServer.create(new InetSocketAddress(adres, port), 0);
        sunucu.createContext("/", this::isle);
        sunucu.setExecutor(Executors.newFixedThreadPool(8));
        sunucu.start();
        return sunucu.getAddress().getPort();
    }

    public void durdur() {
        if (sunucu != null) {
            sunucu.stop(0);
            sunucu = null;
        }
    }

    public int getPort() {
        return sunucu.getAddress().getPort();
    }

    // ------------------------------------------------------------ rotalar

    private void rota(String yontem, String desen, Isleyici isleyici) {
        rotalar.add(new Rota(Pattern.compile(desen), yontem, isleyici));
    }

    private void rotalariKur() {
        rota("GET", "/api/saglik", i -> new Yanit(200, Map.of("durum", "UP", "uygulama", "tk-kargo")));
        rota("GET", "/api/urunler", i -> new Yanit(200, urunler(sistem.urunAra(i.p("ara")))));
        rota("POST", "/api/giris", this::giris);
        rota("POST", "/api/cikis", this::cikis);
        rota("GET", "/api/ben", i -> new Yanit(200, hesapOzeti(girisli(i))));
        rota("GET", "/api/takip/([A-Za-z0-9-]+)", this::girissizTakip);
        rota("GET", "/api/sepet", i -> new Yanit(200, sepet(musteri(i))));
        rota("POST", "/api/sepet", this::sepeteEkle);
        rota("DELETE", "/api/sepet/([0-9]+)", this::sepettenCikar);
        rota("POST", "/api/siparis", this::siparisVer);
        rota("GET", "/api/siparisler", i -> new Yanit(200, siparisler(sistem.getSiparisler(musteri(i)))));
        rota("GET", "/api/kargolarim", this::kargolarim);
        rota("GET", "/api/bildirimler", i -> new Yanit(200, bildirimler(musteri(i))));
        rota("GET", "/api/cuzdan", i -> new Yanit(200, cuzdan(musteri(i))));
        rota("GET", "/api/gorevli/siparisler", i -> new Yanit(200, siparisler(
            sistem.getSiparisler(gorevliHesabi(i)).stream()
                .filter(s -> s.getDurum() == SiparisDurumu.BEKLIYOR).toList())));
        rota("POST", "/api/gorevli/siparisler/([A-Za-z0-9-]+)/kabul", this::siparisKabul);
        rota("POST", "/api/gorevli/siparisler/([A-Za-z0-9-]+)/red", this::siparisRed);
        rota("GET", "/api/gorevli/kargolar", this::gorevliKargolar);
        rota("POST", "/api/gorevli/kargolar/([A-Za-z0-9-]+)/ilerlet", this::kargoIlerlet);
        rota("POST", "/api/gorevli/kargolar/([A-Za-z0-9-]+)/basarisiz", this::teslimEdilemedi);
        rota("POST", "/api/yonetici/bakiye", this::bakiyeYukle);
    }

    // ------------------------------------------------------------ istek yaşam döngüsü

    private void isle(HttpExchange ex) throws IOException {
        try {
            String yol = ex.getRequestURI().getPath();
            String yontem = ex.getRequestMethod();
            if (!yol.startsWith("/api/")) {
                statikDosya(ex, yol, yontem);
                return;
            }
            Rota secilen = null;
            Matcher eslesme = null;
            List<String> izinli = new ArrayList<>();
            for (Rota r : rotalar) {
                Matcher m = r.desen.matcher(yol);
                if (!m.matches()) continue;
                izinli.add(r.yontem);
                if (r.yontem.equals(yontem)) {
                    secilen = r;
                    eslesme = m;
                }
            }
            if (izinli.isEmpty()) {
                json(ex, 404, hata("Bulunamadı: " + yol));
            } else if (secilen == null) {
                ex.getResponseHeaders().set("Allow", String.join(", ", izinli));
                json(ex, 405, hata("Bu adres için " + yontem + " desteklenmiyor."));
            } else {
                Map<String, String> parametre = new LinkedHashMap<>(Json.form(ex.getRequestURI().getRawQuery()));
                String icerikTipi = ex.getRequestHeaders().getFirst("Content-Type");
                String govde = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (icerikTipi == null || icerikTipi.startsWith("application/x-www-form-urlencoded")) {
                    parametre.putAll(Json.form(govde));
                }
                Yanit yanit;
                synchronized (kilit) {
                    Hesap hesap = oturumdakiHesap(ex);
                    yanit = secilen.isleyici.calistir(new Istek(ex, eslesme, parametre, hesap));
                }
                json(ex, yanit.kod, yanit.govde);
            }
        } catch (YetkiHatasi h) {
            json(ex, h.kod, hata(h.getMessage()));
        } catch (IllegalArgumentException h) {
            json(ex, 400, hata(h.getMessage()));
        } catch (IllegalStateException h) {
            json(ex, 409, hata(h.getMessage()));
        } catch (Exception h) {
            json(ex, 500, hata("Sunucu hatası."));
        } finally {
            ex.close();
        }
    }

    private static Map<String, Object> hata(String mesaj) {
        return Map.of("hata", mesaj == null ? "Hata" : mesaj);
    }

    private void json(HttpExchange ex, int kod, Object govde) throws IOException {
        byte[] bayt = Json.yaz(govde).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(kod, bayt.length);
        ex.getResponseBody().write(bayt);
    }

    private void statikDosya(HttpExchange ex, String yol, String yontem) throws IOException {
        if (!yontem.equals("GET")) {
            ex.getResponseHeaders().set("Allow", "GET");
            json(ex, 405, hata("Bu adres için " + yontem + " desteklenmiyor."));
            return;
        }
        String dosya = yol.equals("/") ? "/index.html" : yol;
        if (dosya.contains("..") || !dosya.matches("/[A-Za-z0-9._-]+")) {
            json(ex, 404, hata("Bulunamadı"));
            return;
        }
        try (InputStream in = WebSunucu.class.getResourceAsStream("/web" + dosya)) {
            if (in == null) {
                json(ex, 404, hata("Bulunamadı"));
                return;
            }
            byte[] bayt = in.readAllBytes();
            String tip = dosya.endsWith(".html") ? "text/html; charset=utf-8"
                : dosya.endsWith(".css") ? "text/css; charset=utf-8"
                : dosya.endsWith(".js") ? "application/javascript; charset=utf-8" : "application/octet-stream";
            ex.getResponseHeaders().set("Content-Type", tip);
            ex.sendResponseHeaders(200, bayt.length);
            ex.getResponseBody().write(bayt);
        }
    }

    // ------------------------------------------------------------ oturum

    private Hesap oturumdakiHesap(HttpExchange ex) {
        List<String> cerezler = ex.getRequestHeaders().get("Cookie");
        if (cerezler == null) return null;
        for (String satir : cerezler) {
            for (String c : satir.split(";")) {
                String[] kv = c.trim().split("=", 2);
                if (kv.length == 2 && kv[0].equals(OTURUM_CEREZI)) return oturumlar.get(kv[1]);
            }
        }
        return null;
    }

    private Yanit giris(Istek i) {
        Hesap hesap = hesaplar.girisYap(i.p("kullaniciAdi"), i.p("parola"));
        byte[] b = new byte[18];
        rastgele.nextBytes(b);
        String belirteç = java.util.HexFormat.of().formatHex(b);
        oturumlar.put(belirteç, hesap);
        i.ex.getResponseHeaders().add("Set-Cookie", OTURUM_CEREZI + "=" + belirteç + "; Path=/; HttpOnly; SameSite=Strict");
        return new Yanit(200, hesapOzeti(hesap));
    }

    private Yanit cikis(Istek i) {
        List<String> cerezler = i.ex.getRequestHeaders().get("Cookie");
        if (cerezler != null) {
            for (String satir : cerezler) {
                for (String c : satir.split(";")) {
                    String[] kv = c.trim().split("=", 2);
                    if (kv.length == 2 && kv[0].equals(OTURUM_CEREZI)) oturumlar.remove(kv[1]);
                }
            }
        }
        i.ex.getResponseHeaders().add("Set-Cookie", OTURUM_CEREZI + "=; Path=/; Max-Age=0");
        return new Yanit(200, Map.of("durum", "çıkış yapıldı"));
    }

    private Hesap girisli(Istek i) {
        if (i.hesap == null) throw new YetkiHatasi(401, "Önce giriş yapın.");
        return i.hesap;
    }

    private Hesap musteri(Istek i) {
        Hesap h = girisli(i);
        if (h.getRol() != HesapRolu.MUSTERI) throw new YetkiHatasi(403, "Bu işlem yalnızca müşteri içindir.");
        return h;
    }

    private Hesap gorevliHesabi(Istek i) {
        Hesap h = girisli(i);
        if (h.getRol() != HesapRolu.GOREVLI && h.getRol() != HesapRolu.YONETICI) {
            throw new YetkiHatasi(403, "Bu işlem görevli içindir.");
        }
        return h;
    }

    private Gorevli gorevli(Hesap h) {
        return new Gorevli(h.getAd(), h.getTelefon());
    }

    // ------------------------------------------------------------ uç noktalar

    private Yanit sepeteEkle(Istek i) {
        Hesap h = musteri(i);
        Urun urun = urunBul(i.p("urunId"));
        int adet = sayi(i.p("adet"), 1);
        h.sepeteEkle(urun, adet);
        return new Yanit(201, sepet(h));
    }

    private Yanit sepettenCikar(Istek i) {
        Hesap h = musteri(i);
        h.sepettenCikar(urunBul(i.yol.group(1)));
        return new Yanit(200, sepet(h));
    }

    private Yanit siparisVer(Istek i) {
        Hesap h = musteri(i);
        Siparis s = sistem.sepettenSiparisOlustur(h, i.p("adres"));
        return new Yanit(201, siparis(s));
    }

    private Yanit kargolarim(Istek i) {
        Hesap h = musteri(i);
        List<Map<String, Object>> liste = new ArrayList<>();
        for (Kargo k : sistem.kargolariGetir(h)) {
            Map<String, Object> m = kargoOzeti(k);
            m.put("takipKodu", k.getTakipKodu());
            liste.add(m);
        }
        return new Yanit(200, liste);
    }

    private Yanit girissizTakip(Istek i) {
        Kargo k;
        try {
            k = sistem.girissizTakip(i.yol.group(1), i.p("kod"));
        } catch (IllegalArgumentException h) {
            return new Yanit(404, hata(h.getMessage()));
        }
        KisiselBilgiMaskeleyici m = new KisiselBilgiMaskeleyici();
        Map<String, Object> o = kargoOzeti(k);
        o.put("gonderici", m.ad(k.getGonderici().getAd()));
        o.put("alici", m.ad(k.getAlici().getAd()));
        o.put("aliciTelefon", m.telefon(k.getAlici().getTelefon()));
        o.put("aliciAdres", m.adres(k.getAlici().getAdres()));
        o.put("hareketler", hareketler(k));
        return new Yanit(200, o);
    }

    private Yanit siparisKabul(Istek i) {
        Hesap h = gorevliHesabi(i);
        Kargo k = sistem.siparisKabulEt(gorevli(h), i.yol.group(1).toUpperCase(java.util.Locale.ROOT));
        return new Yanit(200, kargoOzeti(k));
    }

    private Yanit siparisRed(Istek i) {
        Hesap h = gorevliHesabi(i);
        sistem.siparisReddet(gorevli(h), i.yol.group(1).toUpperCase(java.util.Locale.ROOT));
        return new Yanit(200, Map.of("durum", "reddedildi"));
    }

    private Yanit gorevliKargolar(Istek i) {
        gorevliHesabi(i);
        List<Map<String, Object>> liste = new ArrayList<>();
        for (Kargo k : sistem.kargolariGetir()) liste.add(kargoOzeti(k));
        return new Yanit(200, liste);
    }

    private Yanit kargoIlerlet(Istek i) {
        Hesap h = gorevliHesabi(i);
        String no = i.yol.group(1).toUpperCase(java.util.Locale.ROOT);
        String kod = i.p("teslimKodu");
        sistem.kargoIlerlet(gorevli(h), no, kod.isEmpty() ? null : kod, i.p("teslimAlan"));
        return new Yanit(200, kargoOzeti(sistem.kargoBul(no)));
    }

    private Yanit teslimEdilemedi(Istek i) {
        Hesap h = gorevliHesabi(i);
        String no = i.yol.group(1).toUpperCase(java.util.Locale.ROOT);
        sistem.teslimEdilemedi(gorevli(h), no, i.p("neden"));
        return new Yanit(200, kargoOzeti(sistem.kargoBul(no)));
    }

    private Yanit bakiyeYukle(Istek i) {
        Hesap h = girisli(i);
        if (h.getRol() != HesapRolu.YONETICI) throw new YetkiHatasi(403, "Bu işlem yönetici içindir.");
        hesaplar.bakiyeYukle(h, i.p("kullaniciAdi"), sayi(i.p("tutar"), 0));
        return new Yanit(200, Map.of("durum", "yüklendi"));
    }

    // ------------------------------------------------------------ dönüşümler

    private Urun urunBul(String id) {
        int no = sayi(id, -1);
        return sistem.getUrunler().stream().filter(u -> u.getId() == no).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Ürün bulunamadı."));
    }

    private static int sayi(String metin, int varsayilan) {
        if (metin == null || metin.isBlank()) return varsayilan;
        try {
            return Integer.parseInt(metin.trim());
        } catch (NumberFormatException h) {
            throw new IllegalArgumentException("Sayı bekleniyordu: " + metin);
        }
    }

    private static List<Map<String, Object>> urunler(List<Urun> liste) {
        List<Map<String, Object>> sonuc = new ArrayList<>();
        for (Urun u : liste) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.getId());
            m.put("ad", u.getAd());
            m.put("aciklama", u.getAciklama());
            m.put("fiyat", u.getFiyat());
            m.put("agirlikKg", u.getAgirlikKg());
            sonuc.add(m);
        }
        return sonuc;
    }

    private static Map<String, Object> hesapOzeti(Hesap h) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kullaniciAdi", h.getKullaniciAdi());
        m.put("ad", h.getAd());
        m.put("rol", h.getRol());
        m.put("bakiye", h.getBakiye());
        return m;
    }

    private static Map<String, Object> sepet(Hesap h) {
        List<Map<String, Object>> kalemler = new ArrayList<>();
        for (SepetKalemi k : h.getSepetKalemleri()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("urunId", k.getUrun().getId());
            m.put("ad", k.getUrun().getAd());
            m.put("adet", k.getAdet());
            m.put("tutar", k.getTutar());
            kalemler.add(m);
        }
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("kalemler", kalemler);
        o.put("urunTutari", h.getSepetUrunTutari());
        o.put("agirlikKg", h.getSepetAgirligi());
        o.put("kargoUcreti", h.getSepetKargoUcreti());
        o.put("genelToplam", h.getSepetGenelToplam());
        return o;
    }

    private static Map<String, Object> siparis(Siparis s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("numara", s.getNumara());
        m.put("ozet", s.getOzet());
        m.put("urunTutari", s.getUrunTutari());
        m.put("kargoUcreti", s.getKargoUcreti());
        m.put("genelToplam", s.getGenelToplam());
        m.put("durum", s.getDurum());
        m.put("durumBasligi", s.getDurum().getBaslik());
        m.put("takipNumarasi", s.getTakipNumarasi());
        m.put("musteri", s.getHesap().getKullaniciAdi());
        return m;
    }

    private static List<Map<String, Object>> siparisler(List<Siparis> liste) {
        List<Map<String, Object>> sonuc = new ArrayList<>();
        for (Siparis s : liste) sonuc.add(siparis(s));
        return sonuc;
    }

    private static Map<String, Object> kargoOzeti(Kargo k) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("takipNumarasi", k.getTakipNumarasi());
        m.put("durum", k.getDurum());
        m.put("durumBasligi", k.getGorunenDurum());
        m.put("icerik", k.getIcerik());
        m.put("agirlikKg", k.getAgirlikKg());
        m.put("tahminiTeslimat", k.getTahminiTeslimat());
        m.put("teslimAlan", k.getTeslimAlan());
        m.put("teslimatDenemesi", k.getTeslimatDenemesi());
        return m;
    }

    private static List<Map<String, Object>> hareketler(Kargo k) {
        List<Map<String, Object>> liste = new ArrayList<>();
        for (KargoHareketi h : k.getHareketler()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("zaman", h.getZaman());
            m.put("durum", h.getDurum().getBaslik());
            m.put("konum", h.getKonum());
            m.put("aciklama", h.getAciklama());
            liste.add(m);
        }
        return liste;
    }

    private List<Map<String, Object>> bildirimler(Hesap h) {
        List<Map<String, Object>> liste = new ArrayList<>();
        for (Bildirim b : sistem.bildirimleriGetir(h)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("zaman", b.getZaman());
            m.put("mesaj", b.getMesaj());
            m.put("okundu", b.okunduMu());
            liste.add(m);
        }
        return liste;
    }

    private static Map<String, Object> cuzdan(Hesap h) {
        List<Map<String, Object>> hareketler = new ArrayList<>();
        for (ParaHareketi p : h.getParaHareketleri()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("aciklama", p.getAciklama());
            m.put("tutar", p.getTutar());
            hareketler.add(m);
        }
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("bakiye", h.getBakiye());
        o.put("hareketler", hareketler);
        return o;
    }
}
