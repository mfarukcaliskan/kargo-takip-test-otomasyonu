package tk.kargo.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Senaryo JSON'unu ayrıştırır ve şemaya göre doğrular. LLM çıktısı güvenilmez kabul edilir:
 * şemaya uymayan her senaryo geçersiz sayılır ve nedeniyle birlikte raporlanır.
 */
public final class SenaryoAyristirici {
    public static final Set<String> OTURUMLAR = Set.of("anonim", "admin", "faruk", "taha");
    private static final Set<String> YONTEMLER = Set.of("GET", "POST", "DELETE");
    private static final Pattern YOL = Pattern.compile("/[A-Za-z0-9._~%/?&=,:+\\-{}]*");
    private static final ObjectMapper JSON = new ObjectMapper();

    public record Sonuc(List<Senaryo> gecerli, List<String> gecersiz) {}

    private SenaryoAyristirici() {}

    /** Ham metinden (kod çiti ve ön/son metin olabilir) JSON dizisini ayıklar. */
    public static String diziyiAyikla(String ham) {
        if (ham == null) return "";
        String s = ham.strip();
        int bas = s.indexOf('[');
        int son = s.lastIndexOf(']');
        if (bas < 0 || son < bas) return s;
        return s.substring(bas, son + 1);
    }

    public static Sonuc ayristir(String jsonMetni, String kaynak, Set<String> bilinenGereksinimler) {
        List<Senaryo> gecerli = new ArrayList<>();
        List<String> gecersiz = new ArrayList<>();
        JsonNode kok;
        try {
            kok = JSON.readTree(diziyiAyikla(jsonMetni));
        } catch (Exception e) {
            gecersiz.add("Çıktı JSON olarak ayrıştırılamadı: " + kisalt(e.getMessage()));
            return new Sonuc(gecerli, gecersiz);
        }
        if (kok == null || !kok.isArray()) {
            gecersiz.add("Çıktı bir JSON dizisi değil.");
            return new Sonuc(gecerli, gecersiz);
        }
        Set<String> gorulenId = new LinkedHashSet<>();
        int sira = 0;
        for (JsonNode dugum : kok) {
            sira++;
            List<String> hatalar = new ArrayList<>();
            Senaryo s = senaryo(dugum, kaynak, bilinenGereksinimler, hatalar);
            String etiket = dugum.path("id").asText("#" + sira);
            if (s != null && !gorulenId.add(s.id())) hatalar.add("yinelenen id");
            if (hatalar.isEmpty()) gecerli.add(s);
            else gecersiz.add(etiket + ": " + String.join("; ", hatalar));
        }
        return new Sonuc(gecerli, gecersiz);
    }

    private static Senaryo senaryo(JsonNode d, String kaynak, Set<String> bilinen, List<String> hata) {
        if (!d.isObject()) {
            hata.add("senaryo bir nesne değil");
            return null;
        }
        String id = metin(d, "id", hata);
        if (id != null && !id.matches("[A-Za-z0-9_.\\-]{1,40}")) hata.add("id biçimi geçersiz");
        String baslik = metin(d, "baslik", hata);
        String gereksinim = metin(d, "gereksinim", hata);
        if (gereksinim != null && !gereksinim.matches("FR-\\d+")) hata.add("gereksinim FR-NN biçiminde olmalı");
        else if (gereksinim != null && bilinen != null && !bilinen.contains(gereksinim)) {
            hata.add("bilinmeyen gereksinim " + gereksinim);
        }
        String oturum = d.has("oturum") && !d.get("oturum").isNull() ? d.get("oturum").asText() : "anonim";
        if (!OTURUMLAR.contains(oturum)) hata.add("oturum geçersiz: " + oturum);
        List<Senaryo.Adim> adimlar = new ArrayList<>();
        JsonNode a = d.get("adimlar");
        if (a == null || !a.isArray() || a.isEmpty()) {
            hata.add("adimlar boş veya dizi değil");
        } else if (a.size() > 15) {
            hata.add("en fazla 15 adım");
        } else {
            int n = 0;
            for (JsonNode adim : a) {
                n++;
                Senaryo.Adim sonuc = adim(adim, n, hata);
                if (sonuc != null) adimlar.add(sonuc);
            }
        }
        if (!hata.isEmpty()) return null;
        return new Senaryo(id, baslik, gereksinim, oturum, adimlar, kaynak);
    }

    private static Senaryo.Adim adim(JsonNode a, int n, List<String> hata) {
        String on = "adım " + n + ": ";
        if (!a.isObject()) {
            hata.add(on + "nesne değil");
            return null;
        }
        int onceki = hata.size();
        String yontem = a.path("yontem").asText("").toUpperCase();
        if (!YONTEMLER.contains(yontem)) hata.add(on + "yontem geçersiz (" + yontem + ")");
        String yol = a.path("yol").asText("");
        if (!YOL.matcher(yol).matches() || yol.contains("..") || yol.startsWith("//") || !adresKurulabilir(yol)) {
            hata.add(on + "yol göreli ve güvenli olmalı: " + kisalt(yol));
        }
        JsonNode kod = a.get("beklenenKod");
        if (kod == null || !kod.isInt() || kod.asInt() < 100 || kod.asInt() > 599) {
            hata.add(on + "beklenenKod 100-599 arası tamsayı olmalı");
        }
        Map<String, String> govde = haritaDogrula(a.get("govde"), on + "govde", hata);
        Map<String, String> alanlar = haritaDogrula(a.get("beklenenAlanlar"), on + "beklenenAlanlar", hata);
        for (String alan : alanlar.keySet()) {
            if (!alan.startsWith("/") && !alan.startsWith("@")) {
                hata.add(on + "beklenenAlanlar anahtarı '/' veya '@' ile başlamalı: " + kisalt(alan));
            }
        }
        Map<String, String> yakala = haritaDogrula(a.get("yakala"), on + "yakala", hata);
        for (String isaretci : yakala.values()) {
            if (!isaretci.startsWith("/")) {
                hata.add(on + "yakala değeri '/' ile başlamalı: " + kisalt(isaretci));
            }
        }
        List<String> yasakli = new ArrayList<>();
        JsonNode y = a.get("yasakliMetinler");
        if (y != null && !y.isNull()) {
            if (!y.isArray()) hata.add(on + "yasakliMetinler dizi olmalı");
            else y.forEach(e -> yasakli.add(e.asText()));
        }
        String oturum = a.has("oturum") && !a.get("oturum").isNull() ? a.get("oturum").asText() : "";
        if (!oturum.isEmpty() && !OTURUMLAR.contains(oturum)) hata.add(on + "oturum geçersiz: " + oturum);
        if (hata.size() > onceki) return null;
        return new Senaryo.Adim(yontem, yol, govde, kod.asInt(), alanlar, yakala, yasakli, oturum);
    }

    /** {değişken} yerleri doldurulmuş sayıldığında yol geçerli bir adres mi (ör. tek başına "%" değil). */
    private static boolean adresKurulabilir(String yol) {
        try {
            java.net.URI.create("http://sunucu" + yol.replaceAll("\\{[^{}/]*\\}", "x"));
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static Map<String, String> haritaDogrula(JsonNode d, String ad, List<String> hata) {
        Map<String, String> sonuc = new LinkedHashMap<>();
        if (d == null || d.isNull()) return sonuc;
        if (!d.isObject()) {
            hata.add(ad + " nesne olmalı");
            return sonuc;
        }
        d.fields().forEachRemaining(e -> {
            if (e.getValue().isContainerNode()) hata.add(ad + "." + e.getKey() + " düz değer olmalı");
            else sonuc.put(e.getKey(), e.getValue().asText());
        });
        return sonuc;
    }

    private static String metin(JsonNode d, String alan, List<String> hata) {
        JsonNode n = d.get(alan);
        if (n == null || !n.isTextual() || n.asText().isBlank()) {
            hata.add(alan + " eksik veya metin değil");
            return null;
        }
        return n.asText();
    }

    public static String jsonaCevir(List<Senaryo> senaryolar) {
        try {
            return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(senaryolar);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String kisalt(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ");
        return t.length() > 120 ? t.substring(0, 120) + "..." : t;
    }
}
