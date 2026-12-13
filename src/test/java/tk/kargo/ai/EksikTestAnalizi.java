package tk.kargo.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Gereksinimleri mevcut test adlarıyla eşleştirir (kimlik veya anahtar kelime) ve kapsanmayanları listeler.
 * Eşleştirme sezgiseldir: test sınıf/metot adı içinde gereksinim kimliği (FR-05 / fr05) ya da anahtar
 * kelimelerden biri geçiyorsa gereksinim "kapsanıyor" sayılır.
 */
public final class EksikTestAnalizi {
    public record Kapsam(Gereksinim gereksinim, List<String> eslesenTestler, int ajanSenaryoSayisi,
                         boolean httpIleDogrulanabilir) {
        public boolean kapsaniyor() {
            return !eslesenTestler.isEmpty();
        }
    }

    private EksikTestAnalizi() {}

    public static List<Kapsam> analizEt(List<Gereksinim> gereksinimler, List<MevcutTest> testler,
                                        List<Senaryo> senaryolar) {
        List<Kapsam> sonuc = new ArrayList<>();
        for (Gereksinim g : gereksinimler) {
            List<String> eslesen = new ArrayList<>();
            for (MevcutTest t : testler) {
                if (eslesiyor(g, t)) eslesen.add(t.ad());
            }
            int senaryo = (int) senaryolar.stream().filter(s -> s.gereksinim().equals(g.id())).count();
            sonuc.add(new Kapsam(g, eslesen, senaryo,
                !KuralTabanliUretici.httpIleDogrulanamayanlar().contains(g.id())));
        }
        return sonuc;
    }

    static boolean eslesiyor(Gereksinim g, MevcutTest t) {
        String ad = katla(t.sinif() + " " + t.metot());
        String idKucuk = g.id().toLowerCase(Locale.ROOT);
        if (ad.contains(idKucuk) || ad.contains(idKucuk.replace("-", ""))) return true;
        for (String anahtar : g.anahtarlar()) {
            String k = katla(anahtar);
            if (k.length() >= 3 && ad.contains(k)) return true;
        }
        return false;
    }

    /** Küçük harf ve Türkçe karakterleri ASCII'ye katlar (büyük/küçük harf ve aksan farkını yok sayar). */
    static String katla(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case 'İ', 'I', 'ı' -> sb.append('i');
                case 'ş', 'Ş' -> sb.append('s');
                case 'ğ', 'Ğ' -> sb.append('g');
                case 'ü', 'Ü' -> sb.append('u');
                case 'ö', 'Ö' -> sb.append('o');
                case 'ç', 'Ç' -> sb.append('c');
                default -> sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    public static List<Kapsam> kapsanmayanlar(List<Kapsam> hepsi) {
        return hepsi.stream().filter(k -> !k.kapsaniyor()).toList();
    }

    /** Kapsanmayan gereksinim için kural tabanlı test önerisi. */
    public static String oneri(Kapsam k) {
        String tur = k.httpIleDogrulanabilir()
            ? "API entegrasyon testi (src/test/java/tk/kargo/integration, *IT) ve gerekirse E2E senaryosu"
            : "birim testi (*Test) — HTTP ile doğrulanamıyor";
        return k.gereksinim().id() + ": " + tur + " eklenmeli. Gereksinim: " + k.gereksinim().metin();
    }
}
