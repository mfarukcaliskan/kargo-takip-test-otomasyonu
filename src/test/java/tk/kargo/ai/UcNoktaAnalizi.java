package tk.kargo.ai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Basit eksik test analizi: uygulamanın uç nokta listesini (WebSunucu'daki rota satırları) entegrasyon
 * testlerinin çağırdığı uçlarla karşılaştırır. Yalnız çağrıya bakar; cevabın doğrulanıp doğrulanmadığına
 * bakmaz. Selenium testlerinin arayüz üzerinden yaptığı istekler sayılmaz.
 */
public final class UcNoktaAnalizi {
    private static final Pattern ROTA = Pattern.compile("rota\\(\"([A-Z]+)\",\\s*\"([^\"]+)\"");
    private static final Pattern CAGRI = Pattern.compile("\\.(get|post|delete)\\(\\s*(\"/api/[^;]*)");
    private static final Pattern PARCA = Pattern.compile("\\s*(?:\"([^\"]*)\"|([A-Za-z_][\\w.]*(?:\\([^()]*\\))?))\\s*");

    private record Uc(String yontem, String desen) {
        String ad() {
            return yontem + " " + desen.replaceAll("\\([^)]*\\)", "{..}");
        }
    }

    private UcNoktaAnalizi() {}

    public static List<String> ucNoktalari(String sunucuKaynagi) {
        return rotalar(sunucuKaynagi).stream().map(Uc::ad).toList();
    }

    public static List<String> dokunulmayanlar(String sunucuKaynagi, List<String> testKaynaklari) {
        List<Uc> kalan = new ArrayList<>(rotalar(sunucuKaynagi));
        for (String kaynak : testKaynaklari) {
            Matcher m = CAGRI.matcher(kaynak);
            while (m.find()) {
                String yontem = m.group(1).toUpperCase(java.util.Locale.ROOT);
                String yol = yol(m.group(2));
                kalan.removeIf(u -> u.yontem().equals(yontem) && yol.matches(u.desen()));
            }
        }
        return kalan.stream().map(Uc::ad).toList();
    }

    /** Entegrasyon testlerinin kaynak metinleri. */
    public static List<String> entegrasyonKaynaklari(Path proje) throws IOException {
        Path kok = proje.resolve("src/test/java/tk/kargo/integration");
        List<String> sonuc = new ArrayList<>();
        try (Stream<Path> akis = Files.list(kok)) {
            for (Path p : akis.sorted().toList()) sonuc.add(Files.readString(p, StandardCharsets.UTF_8));
        }
        return sonuc;
    }

    private static List<Uc> rotalar(String kaynak) {
        List<Uc> l = new ArrayList<>();
        Matcher m = ROTA.matcher(kaynak);
        while (m.find()) l.add(new Uc(m.group(1), m.group(2)));
        return l;
    }

    /** "a" + degisken + "b" ifadesini yola çevirir; değişkenlerin yerine 1 konur, sorgu kısmı atılır. */
    private static String yol(String ifade) {
        StringBuilder sb = new StringBuilder();
        Matcher m = PARCA.matcher(ifade);
        int konum = 0;
        while (m.region(konum, ifade.length()).lookingAt()) {
            sb.append(m.group(1) != null ? m.group(1) : "1");
            konum = m.end();
            if (konum >= ifade.length() || ifade.charAt(konum) != '+') break;
            konum++;
        }
        int soru = sb.indexOf("?");
        return soru < 0 ? sb.toString() : sb.substring(0, soru);
    }
}
