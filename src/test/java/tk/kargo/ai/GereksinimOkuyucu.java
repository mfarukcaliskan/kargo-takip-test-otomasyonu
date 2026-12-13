package tk.kargo.ai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Gereksinim dosyasını ve mevcut test adlarını okur. */
public final class GereksinimOkuyucu {
    private static final Pattern MADDE =
        Pattern.compile("^\\s*[-*]\\s+\\*\\*(FR-\\d+)\\*\\*\\s*(?:\\(anahtar:\\s*([^)]*)\\))?\\s*:?\\s*(.*)$");
    private static final Pattern SINIF = Pattern.compile("\\b(?:class|record|interface)\\s+(\\w+)");
    private static final Pattern METOT =
        Pattern.compile("@(?:Test|ParameterizedTest|RepeatedTest|TestFactory)\\b[^{;]*?\\bvoid\\s+(\\w+)\\s*\\(");

    private GereksinimOkuyucu() {}

    public static List<Gereksinim> gereksinimleriOku(Path dosya) throws IOException {
        return gereksinimleriAyristir(Files.readString(dosya, StandardCharsets.UTF_8));
    }

    public static List<Gereksinim> gereksinimleriAyristir(String metin) {
        List<Gereksinim> sonuc = new ArrayList<>();
        for (String satir : metin.split("\\R")) {
            Matcher m = MADDE.matcher(satir);
            if (!m.matches()) continue;
            List<String> anahtar = m.group(2) == null ? List.of()
                : Arrays.stream(m.group(2).split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
            sonuc.add(new Gereksinim(m.group(1), anahtar, m.group(3).trim()));
        }
        return sonuc;
    }

    /** Test kök dizinini tarar; ajanın kendi paketi (ai) hariç tutulur. */
    public static List<MevcutTest> testleriTara(Path testKok) throws IOException {
        List<MevcutTest> sonuc = new ArrayList<>();
        if (!Files.isDirectory(testKok)) return sonuc;
        try (Stream<Path> akis = Files.walk(testKok)) {
            for (Path p : akis.filter(x -> x.toString().endsWith(".java")).sorted().toList()) {
                String norm = p.toString().replace('\\', '/');
                if (norm.contains("/tk/kargo/ai/")) continue;
                sonuc.addAll(testleriAyristir(Files.readString(p, StandardCharsets.UTF_8),
                    testKok.relativize(p).toString().replace('\\', '/')));
            }
        }
        return sonuc;
    }

    public static List<MevcutTest> testleriAyristir(String kaynak, String dosya) {
        List<MevcutTest> sonuc = new ArrayList<>();
        Matcher s = SINIF.matcher(kaynak);
        String sinif = s.find() ? s.group(1) : dosya;
        Matcher m = METOT.matcher(kaynak);
        while (m.find()) sonuc.add(new MevcutTest(sinif, m.group(1), dosya));
        return sonuc;
    }
}
