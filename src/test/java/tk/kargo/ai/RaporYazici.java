package tk.kargo.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tk.kargo.ai.EksikTestAnalizi.Kapsam;
import tk.kargo.ai.SenaryoCalistirici.AdimSonucu;
import tk.kargo.ai.SenaryoCalistirici.Bulgu;
import tk.kargo.ai.SenaryoCalistirici.SenaryoSonucu;

/** Raporu Markdown ve JSON olarak yazar. */
public final class RaporYazici {
    private static final ObjectMapper JSON = new ObjectMapper();

    private RaporYazici() {}

    public static void yaz(AjanRaporu r, Path dizin) throws IOException {
        Files.createDirectories(dizin);
        Files.writeString(dizin.resolve("ai-agent-report.md"), markdown(r), StandardCharsets.UTF_8);
        Files.writeString(dizin.resolve("ai-agent-report.json"),
            JSON.writerWithDefaultPrettyPrinter().writeValueAsString(jsonModeli(r)), StandardCharsets.UTF_8);
    }

    public static String markdown(AjanRaporu r) {
        StringBuilder sb = new StringBuilder();
        sb.append("# AI Agent Test Raporu\n\n");
        sb.append("- **Sonuç:** ").append(r.basarili() ? "BAŞARILI" : "BAŞARISIZ").append('\n');
        sb.append("- **Kullanılan mod:** ").append(r.mod.equals("LLM")
            ? "LLM (" + r.llmModeli + ")" : "ÇEVRİMDIŞI (kural tabanlı, LLM kullanılmadı)").append('\n');
        if (!r.llmUyarisi().isEmpty()) sb.append("- **UYARI:** ").append(r.llmUyarisi()).append('\n');
        sb.append("- **Zaman:** ").append(r.zaman).append(" (").append(r.sureMs).append(" ms)\n");
        sb.append("- **Gereksinim sayısı:** ").append(r.gereksinimSayisi)
            .append(" | **Mevcut test metodu:** ").append(r.mevcutTestSayisi).append('\n');
        sb.append("- **Üretilen senaryo:** ").append(r.senaryolar.size());
        if (r.mod.equals("LLM")) sb.append(" (LLM kaynaklı: ").append(r.llmSenaryoSayisi).append(')');
        sb.append(" | **Geçen:** ").append(r.gecen())
            .append(" | **Kalan:** ").append(r.kalanlar().size())
            .append(" | **Uyarı:** ").append(r.uyarilar().size()).append('\n');
        sb.append("- **Beklenmeyen davranış:** ").append(r.beklenmeyenDavranislar().size()).append("\n\n");

        sb.append("## Mod açıklaması\n\n");
        for (String n : r.modNotlari) sb.append("- ").append(n).append('\n');
        if (!r.gecersizLlmCiktilari.isEmpty()) {
            sb.append("\n### LLM çıktı doğrulaması: geçersiz sayılan senaryolar (")
                .append(r.gecersizLlmCiktilari.size()).append(")\n\n");
            for (String g : r.gecersizLlmCiktilari) sb.append("- ").append(g).append('\n');
        }

        sb.append("\n## Senaryo sonuçları\n\n| Id | Gereksinim | Kaynak | Başlık | Sonuç |\n|---|---|---|---|---|\n");
        for (SenaryoSonucu s : r.sonuclar) {
            String durum = s.gecti() ? "GEÇTİ" : r.uyariMi(s) ? "UYARI" : "KALDI";
            sb.append("| ").append(s.senaryo().id()).append(" | ").append(s.senaryo().gereksinim()).append(" | ")
                .append(s.senaryo().kaynak()).append(" | ").append(kacis(s.senaryo().baslik())).append(" | ")
                .append(durum).append(" |\n");
        }

        sb.append("\n## Beklenmeyen davranışlar\n\n");
        List<Map.Entry<String, Bulgu>> bd = r.beklenmeyenDavranislar();
        if (bd.isEmpty()) sb.append("Tespit edilmedi (5xx, sızıntı, yığın izi, beklenmeyen kod yok).\n");
        for (Map.Entry<String, Bulgu> e : bd) {
            sb.append("- `").append(e.getKey()).append("` adım ").append(e.getValue().adimNo()).append(" [")
                .append(e.getValue().tur()).append("]: ").append(e.getValue().ayrinti()).append('\n');
        }

        sb.append("\n## Başarısız senaryolar: log ve olası neden\n\n");
        List<SenaryoSonucu> basarisiz = new ArrayList<>(r.kalanlar());
        basarisiz.addAll(r.uyarilar());
        if (basarisiz.isEmpty()) sb.append("Başarısız senaryo yok.\n");
        for (SenaryoSonucu s : basarisiz) {
            sb.append("### ").append(s.senaryo().id()).append(" — ").append(s.senaryo().baslik()).append("\n\n");
            sb.append("Gereksinim: ").append(s.senaryo().gereksinim()).append("\n\n```\n");
            for (String l : s.log()) sb.append(l).append('\n');
            sb.append("```\n\nİhlaller:\n");
            for (AdimSonucu a : s.adimlar()) {
                for (String i : a.ihlaller()) sb.append("- adım ").append(a.no()).append(": ").append(i).append('\n');
            }
            sb.append("\n**Olası neden:** ").append(r.olasiNedenler.getOrDefault(s.senaryo().id(), "-")).append("\n\n");
        }

        sb.append("## Eksik test: dokunulmayan uç noktalar\n\n");
        sb.append("Entegrasyon testlerinin çağırdığı uç nokta: ").append(r.ucNoktaSayisi - r.dokunulmayanUclar.size())
            .append(" / ").append(r.ucNoktaSayisi).append(". Yalnız çağrıya bakılır; Selenium istekleri sayılmaz.\n\n");
        for (String u : r.dokunulmayanUclar) sb.append("- Eksik test: `").append(u).append("`\n");
        if (r.dokunulmayanUclar.isEmpty()) sb.append("Dokunulmayan uç nokta yok.\n");
        sb.append('\n');

        sb.append("## Mevcut testlerdeki eksikler (gereksinim kapsamı)\n\n");
        List<Kapsam> eksik = r.kapsanmayanlar();
        sb.append("Kapsanan gereksinim: ").append(r.kapsam.size() - eksik.size()).append(" / ").append(r.kapsam.size())
            .append(". Eşleştirme sezgiseldir (test adlarında FR kimliği veya anahtar kelime aranır).\n\n");
        sb.append("| Gereksinim | Mevcut test eşleşmesi | Ajan senaryosu | Durum |\n|---|---|---|---|\n");
        for (Kapsam k : r.kapsam) {
            sb.append("| ").append(k.gereksinim().id()).append(" | ").append(k.eslesenTestler().size())
                .append(" | ").append(k.ajanSenaryoSayisi()).append(" | ")
                .append(k.kapsaniyor() ? "kapsanıyor" : "EKSİK").append(" |\n");
        }
        if (!eksik.isEmpty()) {
            sb.append("\n### Eksik test önerileri\n\n");
            for (Kapsam k : eksik) sb.append("- ").append(EksikTestAnalizi.oneri(k)).append('\n');
        }
        if (!r.eksikTestLlmYorumu.isBlank()) {
            sb.append("\n### LLM yorumu (eksik testler, doğrulanmadı)\n\n").append(r.eksikTestLlmYorumu).append('\n');
        }
        return sb.toString();
    }

    private static String kacis(String s) {
        return s.replace("|", "\\|").replace("\n", " ");
    }

    private static Map<String, Object> jsonModeli(AjanRaporu r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sonuc", r.basarili() ? "BASARILI" : "BASARISIZ");
        m.put("mod", r.mod);
        m.put("llmModeli", r.llmModeli);
        m.put("modNotlari", r.modNotlari);
        m.put("zaman", r.zaman);
        m.put("sureMs", r.sureMs);
        m.put("gereksinimSayisi", r.gereksinimSayisi);
        m.put("mevcutTestSayisi", r.mevcutTestSayisi);
        m.put("uretilenSenaryo", r.senaryolar.size());
        m.put("llmSenaryoSayisi", r.llmSenaryoSayisi);
        m.put("gecen", r.gecen());
        m.put("kalan", r.kalanlar().size());
        m.put("uyari", r.uyarilar().size());
        m.put("gecersizLlmCiktilari", r.gecersizLlmCiktilari);
        List<Object> sonuclar = new ArrayList<>();
        for (SenaryoSonucu s : r.sonuclar) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("id", s.senaryo().id());
            o.put("gereksinim", s.senaryo().gereksinim());
            o.put("kaynak", s.senaryo().kaynak());
            o.put("baslik", s.senaryo().baslik());
            o.put("durum", s.gecti() ? "GECTI" : r.uyariMi(s) ? "UYARI" : "KALDI");
            if (!s.gecti()) {
                o.put("log", s.log());
                o.put("bulgular", s.bulgular());
                o.put("olasiNeden", r.olasiNedenler.getOrDefault(s.senaryo().id(), ""));
            }
            sonuclar.add(o);
        }
        m.put("senaryolar", sonuclar);
        List<Object> bd = new ArrayList<>();
        for (Map.Entry<String, Bulgu> e : r.beklenmeyenDavranislar()) {
            bd.add(Map.of("senaryo", e.getKey(), "tur", e.getValue().tur(), "adim", e.getValue().adimNo(),
                "ayrinti", e.getValue().ayrinti()));
        }
        m.put("beklenmeyenDavranislar", bd);
        List<Object> kapsam = new ArrayList<>();
        for (Kapsam k : r.kapsam) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("gereksinim", k.gereksinim().id());
            o.put("eslesenTestler", k.eslesenTestler());
            o.put("ajanSenaryoSayisi", k.ajanSenaryoSayisi());
            o.put("kapsaniyor", k.kapsaniyor());
            kapsam.add(o);
        }
        m.put("kapsam", kapsam);
        m.put("dokunulmayanUclar", r.dokunulmayanUclar);
        m.put("eksikTestOnerileri", r.kapsanmayanlar().stream().map(EksikTestAnalizi::oneri).toList());
        m.put("eksikTestLlmYorumu", r.eksikTestLlmYorumu);
        return m;
    }
}
