package tk.kargo.ai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Korumalı uç listesi WebSunucu kaynağından okunur: işlevi YetkiHatasi fırlatan bir denetimi
 * (doğrudan ya da dolaylı) çağıran rota korumalıdır. Bir uçtan denetim silinirse liste onu
 * korumasız sayar; bunu entegrasyon testlerindeki yetki testleri yakalar.
 */
final class YetkiHaritasi {
    private static final Pattern METOT = Pattern.compile(
        "(?m)^ {4}(?:private|public)(?: static)? [\\w<>\\[\\], .]+? (\\w+)\\([^)]*\\)(?: throws [\\w, ]+)? \\{");
    private static final Pattern ROTA = Pattern.compile("\\s*\"([A-Z]+)\",\\s*\"([^\"]+)\",\\s*(.*)", Pattern.DOTALL);
    private static final Pattern ISLEV_ADI = Pattern.compile("this::(\\w+)");
    private static final String RET = "new YetkiHatasi(";

    private record Uc(String yontem, Pattern desen) {}

    private final List<Uc> korumaliUclar;

    private YetkiHaritasi(List<Uc> korumaliUclar) {
        this.korumaliUclar = korumaliUclar;
    }

    static YetkiHaritasi oku(Path proje) throws IOException {
        return kaynaktan(Files.readString(proje.resolve("src/main/java/tk/kargo/WebSunucu.java"), StandardCharsets.UTF_8));
    }

    static YetkiHaritasi kaynaktan(String kaynak) {
        Map<String, String> metotlar = metotlar(kaynak);
        Set<String> denetimler = denetimler(metotlar);
        List<Uc> l = new ArrayList<>();
        String[] parcalar = metotlar.getOrDefault("rotalariKur", "").split("\\brota\\(");
        for (int i = 1; i < parcalar.length; i++) {
            Matcher m = ROTA.matcher(parcalar[i]);
            if (!m.matches()) continue;
            Matcher ad = ISLEV_ADI.matcher(m.group(3));
            String islev = ad.lookingAt() ? metotlar.getOrDefault(ad.group(1), "") : m.group(3);
            if (redderMi(islev, denetimler)) l.add(new Uc(m.group(1), Pattern.compile(m.group(2))));
        }
        // Kaynağın biçimi değişip hiçbir uç okunamazsa kural sessizce devre dışı kalmasın.
        if (l.isEmpty()) throw new IllegalStateException("WebSunucu kaynağında korumalı uç bulunamadı.");
        return new YetkiHaritasi(l);
    }

    boolean korumali(String yontem, String yol) {
        String sade = yol.split("\\?", 2)[0];
        return korumaliUclar.stream().anyMatch(u -> u.yontem().equals(yontem) && u.desen().matcher(sade).matches());
    }

    /** Metot adı → gövdesi (süslü ayraç sayılarak). */
    private static Map<String, String> metotlar(String kaynak) {
        Map<String, String> sonuc = new LinkedHashMap<>();
        Matcher m = METOT.matcher(kaynak);
        while (m.find()) {
            int derinlik = 1;
            int i = m.end();
            while (i < kaynak.length() && derinlik > 0) {
                char c = kaynak.charAt(i++);
                if (c == '{') derinlik++;
                else if (c == '}') derinlik--;
            }
            sonuc.put(m.group(1), kaynak.substring(m.end(), i));
        }
        return sonuc;
    }

    /** YetkiHatasi fırlatan metotlar ve onları çağıranlar. */
    private static Set<String> denetimler(Map<String, String> metotlar) {
        Set<String> sonuc = new LinkedHashSet<>();
        boolean degisti = true;
        while (degisti) {
            degisti = false;
            for (Map.Entry<String, String> e : metotlar.entrySet()) {
                if (!sonuc.contains(e.getKey()) && redderMi(e.getValue(), sonuc)) {
                    sonuc.add(e.getKey());
                    degisti = true;
                }
            }
        }
        return sonuc;
    }

    private static boolean redderMi(String govde, Set<String> denetimler) {
        return govde.contains(RET)
            || denetimler.stream().anyMatch(d -> Pattern.compile("\\b" + d + "\\(").matcher(govde).find());
    }
}
