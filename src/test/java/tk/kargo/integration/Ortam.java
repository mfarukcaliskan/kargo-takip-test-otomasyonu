package tk.kargo.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tk.kargo.HesapServisi;
import tk.kargo.KargoSistemi;
import tk.kargo.WebSunucu;

/**
 * Entegrasyon testleri için ortak destek: her test kendi KargoSistemi/HesapServisi/WebSunucu
 * örneğini kurar (test izolasyonu) ve rastgele boş portta çalıştırır.
 */
final class Ortam implements AutoCloseable {
    static final ObjectMapper JSON = new ObjectMapper();
    static final String ADRES = "Malatya Battalgazi Fırat Mahallesi Atatürk Sokak No 15";

    final KargoSistemi sistem;
    final HesapServisi hesaplar;
    final WebSunucu sunucu;
    final int port;

    Ortam() throws IOException {
        this(new KargoSistemi(), new HesapServisi());
    }

    Ortam(KargoSistemi sistem, HesapServisi hesaplar) throws IOException {
        this.sistem = sistem;
        this.hesaplar = hesaplar;
        this.sunucu = new WebSunucu(sistem, hesaplar);
        this.port = sunucu.baslat(0);
    }

    /** Çerez deposu kendine ait yeni bir istemci (yeni oturum). */
    Istemci istemci() {
        return new Istemci(port);
    }

    /** Verilen hesapla giriş yapmış yeni bir istemci; giriş 200 dönmezse hata fırlatır. */
    Istemci girisli(String kullanici, String parola) throws Exception {
        Istemci i = istemci();
        Yanit y = i.post("/api/giris", "kullaniciAdi", kullanici, "parola", parola);
        if (y.kod != 200) throw new AssertionError("Giriş başarısız (" + kullanici + "): " + y.kod + " " + y.govde);
        return i;
    }

    Istemci taha() throws Exception { return girisli("taha", "fenerbahçe1907"); }
    Istemci gorevli() throws Exception { return girisli("faruk", "weghkraldır"); }
    Istemci admin() throws Exception { return girisli("admin", "admin123"); }

    @Override
    public void close() {
        sunucu.durdur();
    }

    /** Bildirim mesajlarından ilk eşleşen grubu çıkarır. */
    static String ayikla(JsonNode bildirimler, String desen) {
        Pattern p = Pattern.compile(desen);
        for (JsonNode b : bildirimler) {
            Matcher m = p.matcher(b.get("mesaj").asText());
            if (m.find()) return m.group(1);
        }
        return null;
    }

    static final class Yanit {
        final int kod;
        final String govde;
        final HttpResponse<String> ham;

        Yanit(HttpResponse<String> ham) {
            this.ham = ham;
            this.kod = ham.statusCode();
            this.govde = ham.body();
        }

        String baslik(String ad) {
            return ham.headers().firstValue(ad).orElse(null);
        }

        JsonNode json() {
            try {
                return JSON.readTree(govde);
            } catch (IOException e) {
                throw new AssertionError("Geçerli JSON değil: " + govde, e);
            }
        }

        @Override
        public String toString() {
            return kod + " " + govde;
        }
    }

    static final class Istemci {
        private final HttpClient http;
        private final String taban;

        Istemci(int port) {
            this.taban = "http://127.0.0.1:" + port;
            this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .cookieHandler(new CookieManager())
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        }

        Yanit get(String yol) throws Exception {
            return gonder(istek(yol).GET().build());
        }

        Yanit delete(String yol) throws Exception {
            return gonder(istek(yol).DELETE().build());
        }

        /** Form alanları ad, değer, ad, değer... biçiminde verilir. */
        Yanit post(String yol, String... alanlar) throws Exception {
            return yontem("POST", yol, form(alanlar));
        }

        Yanit yontem(String yontem, String yol, String govde) throws Exception {
            return gonder(istek(yol)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .method(yontem, HttpRequest.BodyPublishers.ofString(govde)).build());
        }

        Yanit jsonGovdeyle(String yol, String json) throws Exception {
            return gonder(istek(yol).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build());
        }

        Yanit cerezle(String yol, String cerez) throws Exception {
            return gonder(HttpRequest.newBuilder(URI.create(taban + yol))
                .header("Cookie", cerez).GET().build());
        }

        private HttpRequest.Builder istek(String yol) {
            return HttpRequest.newBuilder(URI.create(taban + yol)).timeout(Duration.ofSeconds(20));
        }

        private Yanit gonder(HttpRequest r) throws Exception {
            return new Yanit(http.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)));
        }

        static String form(String... alanlar) {
            Map<String, String> m = new LinkedHashMap<>();
            for (int i = 0; i + 1 < alanlar.length; i += 2) m.put(alanlar[i], alanlar[i + 1]);
            StringBuilder sb = new StringBuilder();
            m.forEach((k, v) -> {
                if (sb.length() > 0) sb.append('&');
                sb.append(URLEncoder.encode(k, StandardCharsets.UTF_8)).append('=')
                    .append(URLEncoder.encode(v, StandardCharsets.UTF_8));
            });
            return sb.toString();
        }
    }
}
