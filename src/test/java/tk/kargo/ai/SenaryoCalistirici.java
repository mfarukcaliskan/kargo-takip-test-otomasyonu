package tk.kargo.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Bir senaryoyu çalışan uygulamaya HTTP ile uygular, yanıtı beklentiyle karşılaştırır ve
 * "beklenmeyen davranış" (5xx, beklenmeyen kod, sızıntı, yığın izi) tespit eder.
 */
public class SenaryoCalistirici {
    /** Hazır hesapların parolaları: oturum açmak ve sızıntı denetimi için. */
    static final Map<String, String> PAROLALAR = Map.of(
        "admin", "admin123", "faruk", "weghkraldır", "taha", "fenerbahçe1907");

    private static final Pattern YIGIN_IZI = Pattern.compile(
        "(?m)^\\s*at [\\w.$]+\\(|\\bException\\b|\\bat tk\\.kargo\\.|java\\.lang\\.|java\\.util\\.|NullPointer|Caused by:");
    private static final Pattern TAM_TELEFON = Pattern.compile("(?<!\\d)(?:\\+90)?05\\d{9}(?!\\d)");
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Tespit edilen beklenmeyen davranış. tur: SUNUCU_HATASI, BEKLENMEYEN_KOD, SIZINTI, YIGIN_IZI, YETKI_ACIGI, ISTEK_HATASI... */
    public record Bulgu(String tur, int adimNo, String ayrinti) {}

    public record AdimSonucu(int no, String yontem, String yol, int beklenenKod, int gercekKod,
                             String govdeOzeti, List<String> ihlaller) {
        public boolean gecti() {
            return ihlaller.isEmpty();
        }
    }

    public record SenaryoSonucu(Senaryo senaryo, boolean gecti, List<AdimSonucu> adimlar,
                                List<Bulgu> bulgular, List<String> log) {
        /** Beklenmeyen davranış: beklenti tutmama dışındaki ciddi bulgular. */
        public List<Bulgu> beklenmeyenDavranislar() {
            return bulgular.stream().filter(b -> !b.tur().equals("BEKLENTI")).toList();
        }
    }

    private final HttpClient istemci = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();

    private final YetkiHaritasi yetki;

    SenaryoCalistirici(YetkiHaritasi yetki) {
        this.yetki = yetki;
    }

    public SenaryoSonucu calistir(Senaryo senaryo, String tabanUrl) {
        List<AdimSonucu> sonuclar = new ArrayList<>();
        List<Bulgu> bulgular = new ArrayList<>();
        List<String> log = new ArrayList<>();
        Map<String, String> oturumCerezleri = new HashMap<>();
        Map<String, String> degiskenler = new HashMap<>();
        int no = 0;
        for (Senaryo.Adim adim : senaryo.adimlar()) {
            no++;
            String kullanici = adim.oturum() == null || adim.oturum().isBlank() ? senaryo.oturum() : adim.oturum();
            List<String> ihlaller = new ArrayList<>();
            String yol = yolaYerlestir(adim.yol(), degiskenler);
            if (yol.contains("{")) {
                // Önceki adımda yakalanmayan değişken: senaryonun beklentisi tutmadı, istek gönderilmez.
                String m = "yoldaki değişken doldurulamadı: " + yol;
                ihlaller.add(m);
                bulgular.add(new Bulgu("BEKLENTI", no, m));
                log.add("#" + no + " " + adim.yontem() + " " + yol + " -> " + m);
                sonuclar.add(new AdimSonucu(no, adim.yontem(), yol, adim.beklenenKod(), -1, "", ihlaller));
                break;
            }
            try {
                String cerez = null;
                if (!"anonim".equals(kullanici)) {
                    cerez = oturumCerezleri.get(kullanici);
                    if (cerez == null) {
                        cerez = girisYap(tabanUrl, kullanici);
                        oturumCerezleri.put(kullanici, cerez);
                    }
                }
                HttpResponse<String> yanit = istek(tabanUrl, adim, yol, degiskenler, cerez);
                String govde = yanit.body() == null ? "" : yanit.body();
                String ozet = ozet(govde);
                log.add("#" + no + " " + adim.yontem() + " " + yol + " [" + kullanici + "] -> " + yanit.statusCode()
                    + " " + ozet);
                genelDenetim(adim, yanit, govde, kullanici, "llm".equals(senaryo.kaynak()), no, ihlaller, bulgular);
                if (yanit.statusCode() != adim.beklenenKod()) {
                    String m = "beklenen kod " + adim.beklenenKod() + ", gelen " + yanit.statusCode();
                    ihlaller.add(m);
                    if (yanit.statusCode() < 500) {
                        // Korumalı uçta ret beklenirken başarı gelmesi olası yetki açığıdır; uyarıya indirilmez.
                        // Herkese açık uçta aynı beklenti modelin hatasıdır.
                        boolean retBekleniyordu = adim.beklenenKod() == 401 || adim.beklenenKod() == 403;
                        String tur = retBekleniyordu && yanit.statusCode() / 100 == 2 && yetki.korumali(adim.yontem(), yol)
                            ? "YETKI_ACIGI" : "BEKLENMEYEN_KOD";
                        bulgular.add(new Bulgu(tur, no, m));
                    }
                }
                JsonNode kok = jsonOku(govde);
                alanlariDenetle(adim, yanit, kok, govde, no, ihlaller, bulgular);
                for (Map.Entry<String, String> y : adim.yakala().entrySet()) {
                    JsonNode d = kok == null ? null : kok.at(y.getValue());
                    if (d == null || d.isMissingNode() || d.isNull()) {
                        String m = "yakalanamadı: " + y.getKey() + " <- " + y.getValue();
                        ihlaller.add(m);
                        bulgular.add(new Bulgu("BEKLENTI", no, m));
                    } else {
                        degiskenler.put(y.getKey(), d.asText());
                    }
                }
                sonuclar.add(new AdimSonucu(no, adim.yontem(), yol, adim.beklenenKod(), yanit.statusCode(),
                    ozet, ihlaller));
            } catch (Exception e) {
                String m = "istek yapılamadı: " + e.getClass().getSimpleName() + " " + e.getMessage();
                ihlaller.add(m);
                bulgular.add(new Bulgu("ISTEK_HATASI", no, m));
                log.add("#" + no + " " + adim.yontem() + " " + yol + " -> " + m);
                sonuclar.add(new AdimSonucu(no, adim.yontem(), yol, adim.beklenenKod(), -1, "", ihlaller));
                break;
            }
        }
        boolean gecti = sonuclar.stream().allMatch(AdimSonucu::gecti) && sonuclar.size() == senaryo.adimlar().size();
        return new SenaryoSonucu(senaryo, gecti, sonuclar, bulgular, log);
    }

    private String girisYap(String taban, String kullanici) throws Exception {
        String parola = PAROLALAR.get(kullanici);
        if (parola == null) throw new IllegalStateException("bilinmeyen oturum: " + kullanici);
        String govde = "kullaniciAdi=" + kodla(kullanici) + "&parola=" + kodla(parola);
        HttpRequest r = HttpRequest.newBuilder(URI.create(taban + "/api/giris"))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            .POST(HttpRequest.BodyPublishers.ofString(govde)).build();
        HttpResponse<String> y = istemci.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (y.statusCode() != 200) {
            throw new IllegalStateException(kullanici + " oturumu açılamadı (HTTP " + y.statusCode() + ")");
        }
        for (String c : y.headers().allValues("Set-Cookie")) {
            String kv = c.split(";", 2)[0];
            if (kv.contains("=") && !kv.endsWith("=")) return kv;
        }
        throw new IllegalStateException(kullanici + " için oturum çerezi gelmedi");
    }

    private HttpResponse<String> istek(String taban, Senaryo.Adim adim, String yol,
                                       Map<String, String> degiskenler, String cerez) throws Exception {
        StringBuilder form = new StringBuilder();
        for (Map.Entry<String, String> e : adim.govde().entrySet()) {
            if (form.length() > 0) form.append('&');
            form.append(kodla(e.getKey())).append('=').append(kodla(yerineKoy(e.getValue(), degiskenler)));
        }
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(taban + yol)).timeout(Duration.ofSeconds(10));
        if (cerez != null) b.header("Cookie", cerez);
        boolean govdeli = adim.yontem().equals("POST");
        if (govdeli) b.header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        b.method(adim.yontem(), govdeli ? HttpRequest.BodyPublishers.ofString(form.toString())
            : HttpRequest.BodyPublishers.noBody());
        return istemci.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private void genelDenetim(Senaryo.Adim adim, HttpResponse<String> yanit, String govde, String kullanici,
                              boolean modelSenaryosu, int no, List<String> ihlaller, List<Bulgu> bulgular) {
        int kod = yanit.statusCode();
        // Model 5xx "beklese" de sunucu hatası gerçek hatadır.
        if (kod >= 500 && (modelSenaryosu || adim.beklenenKod() != kod)) {
            String m = "sunucu hatası " + kod;
            ihlaller.add(m);
            bulgular.add(new Bulgu("SUNUCU_HATASI", no, m + " " + ozet(govde)));
        }
        if (YIGIN_IZI.matcher(govde).find()) {
            String m = "yanıt gövdesinde yığın izi/iç ayrıntı izi";
            ihlaller.add(m);
            bulgular.add(new Bulgu("YIGIN_IZI", no, m + ": " + ozet(govde)));
        }
        for (Map.Entry<String, String> p : PAROLALAR.entrySet()) {
            if (govde.contains(p.getValue())) {
                String m = "yanıt " + p.getKey() + " parolasını içeriyor";
                ihlaller.add(m);
                bulgular.add(new Bulgu("SIZINTI", no, m));
            }
        }
        if (govde.contains("TKOTURUM")) {
            ihlaller.add("yanıt gövdesinde oturum belirteci adı");
            bulgular.add(new Bulgu("SIZINTI", no, "oturum çerezi adı gövdede"));
        }
        if ("anonim".equals(kullanici) && TAM_TELEFON.matcher(govde).find()) {
            String m = "girişsiz yanıtta maskelenmemiş telefon numarası";
            ihlaller.add(m);
            bulgular.add(new Bulgu("SIZINTI", no, m));
        }
        for (String y : adim.yasakliMetinler()) {
            if (!y.isEmpty() && govde.contains(y)) {
                String m = "yanıtta bulunmaması gereken metin: \"" + y + "\"";
                ihlaller.add(m);
                // Yasak metni model seçtiyse bu onun beklentisidir; ajanın kendi sızıntı kontrolleri yukarıdadır.
                bulgular.add(new Bulgu(modelSenaryosu ? "BEKLENTI" : "SIZINTI", no, m));
            }
        }
        String tip = yanit.headers().firstValue("Content-Type").orElse("");
        if (adim.yol().startsWith("/api/") && kod != 204 && !tip.contains("json")) {
            String m = "API yanıtı JSON değil (Content-Type: " + tip + ")";
            ihlaller.add(m);
            bulgular.add(new Bulgu("JSON_DEGIL", no, m));
        }
    }

    private void alanlariDenetle(Senaryo.Adim adim, HttpResponse<String> yanit, JsonNode kok, String govde,
                                 int no, List<String> ihlaller, List<Bulgu> bulgular) {
        for (Map.Entry<String, String> e : adim.beklenenAlanlar().entrySet()) {
            String isaretci = e.getKey();
            String beklenti = e.getValue();
            String gercek;
            boolean var;
            if (isaretci.startsWith("@")) {
                var = yanit.headers().firstValue(isaretci.substring(1)).isPresent();
                gercek = yanit.headers().firstValue(isaretci.substring(1)).orElse(null);
            } else {
                JsonNode d = kok == null ? null : kok.at(isaretci);
                var = d != null && !d.isMissingNode() && !d.isNull();
                gercek = var ? d.asText() : null;
            }
            String sorun = karsilastir(isaretci, beklenti, var, gercek);
            if (sorun != null) {
                ihlaller.add(sorun);
                bulgular.add(new Bulgu("BEKLENTI", no, sorun));
            }
        }
    }

    static String karsilastir(String isaretci, String beklenti, boolean var, String gercek) {
        if (beklenti.equals("*")) return var ? null : isaretci + " bekleniyordu ama yok";
        if (beklenti.equals("!")) return var ? isaretci + " bulunmamalıydı (değer: " + kisalt(gercek) + ")" : null;
        if (beklenti.startsWith("!~")) {
            return var && gercek.contains(beklenti.substring(2))
                ? isaretci + " \"" + beklenti.substring(2) + "\" içermemeliydi (değer: " + kisalt(gercek) + ")" : null;
        }
        if (beklenti.startsWith("~")) {
            return var && gercek.contains(beklenti.substring(1)) ? null
                : isaretci + " \"" + beklenti.substring(1) + "\" içermeliydi (değer: " + kisalt(gercek) + ")";
        }
        if ((beklenti.startsWith(">") || beklenti.startsWith("<")) && var) {
            try {
                double g = Double.parseDouble(gercek);
                double b = Double.parseDouble(beklenti.substring(1));
                boolean tamam = beklenti.startsWith(">") ? g > b : g < b;
                return tamam ? null : isaretci + " " + beklenti + " olmalıydı (değer: " + gercek + ")";
            } catch (NumberFormatException ex) {
                return isaretci + " sayısal değil (değer: " + kisalt(gercek) + ")";
            }
        }
        if (!var) return isaretci + " = " + beklenti + " bekleniyordu ama alan yok";
        return gercek.equals(beklenti) ? null
            : isaretci + " = " + beklenti + " bekleniyordu, gelen: " + kisalt(gercek);
    }

    private static JsonNode jsonOku(String govde) {
        try {
            return govde.isBlank() ? null : JSON.readTree(govde);
        } catch (Exception e) {
            return null;
        }
    }

    private static String yerineKoy(String metin, Map<String, String> degiskenler) {
        String s = metin;
        for (Map.Entry<String, String> e : degiskenler.entrySet()) {
            s = s.replace("{" + e.getKey() + "}", e.getValue());
        }
        return s;
    }

    /** Yola konan değer URL kodlanır (boşluk "%20"); sunucu çözünce aynı değeri alır. */
    private static String yolaYerlestir(String yol, Map<String, String> degiskenler) {
        Map<String, String> kodlu = new HashMap<>();
        degiskenler.forEach((ad, deger) -> kodlu.put(ad, kodla(deger).replace("+", "%20")));
        return yerineKoy(yol, kodlu);
    }

    private static String kodla(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String ozet(String govde) {
        return kisalt(govde.replaceAll("\\s+", " "));
    }

    private static String kisalt(String s) {
        if (s == null) return "null";
        return s.length() > 200 ? s.substring(0, 200) + "..." : s;
    }
}
