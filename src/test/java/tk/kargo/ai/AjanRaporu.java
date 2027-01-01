package tk.kargo.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tk.kargo.ai.EksikTestAnalizi.Kapsam;
import tk.kargo.ai.SenaryoCalistirici.Bulgu;
import tk.kargo.ai.SenaryoCalistirici.SenaryoSonucu;

/** Ajanın tüm çıktısı: senaryolar, sonuçlar, kapsam analizi ve yorumlar. */
public class AjanRaporu {
    public String zaman;
    public long sureMs;
    /** "LLM" veya "CEVRIMDISI" */
    public String mod;
    public String llmModeli = "";
    public List<String> modNotlari = new ArrayList<>();
    public int gereksinimSayisi;
    public int mevcutTestSayisi;
    public List<Senaryo> senaryolar = new ArrayList<>();
    public int llmSenaryoSayisi;
    public List<String> gecersizLlmCiktilari = new ArrayList<>();
    public List<SenaryoSonucu> sonuclar = new ArrayList<>();
    public List<Kapsam> kapsam = new ArrayList<>();
    public String eksikTestLlmYorumu = "";
    public int ucNoktaSayisi;
    public List<String> dokunulmayanUclar = new ArrayList<>();
    /** senaryo id -> olası neden yorumu */
    public Map<String, String> olasiNedenler = new LinkedHashMap<>();
    public boolean llmKatiMod;
    /** Model yapılandırıldığı halde hiçbir denemede cevap alınamadı. */
    public boolean llmUlasilamadi;

    /** LLM kaynaklı senaryolarda yalnızca beklenti uyuşmazlığı varsa (katı mod kapalıyken) uyarı sayılır. */
    public boolean uyariMi(SenaryoSonucu s) {
        if (s.gecti() || llmKatiMod || !"llm".equals(s.senaryo().kaynak())) return false;
        return s.bulgular().stream().allMatch(b -> b.tur().equals("BEKLENTI") || b.tur().equals("BEKLENMEYEN_KOD"));
    }

    /** Dil modelinden hiç senaryo gelmediyse uyarı metni, geldiyse boş. Pipeline'ı durdurmaz. */
    public String llmUyarisi() {
        if (!"LLM".equals(mod)) return "Dil modeli kullanılmadı; yalnızca kural tabanlı senaryolar çalıştı.";
        if (llmSenaryoSayisi == 0) return "Dil modelinden geçerli senaryo alınamadı; yalnızca kural tabanlı senaryolar çalıştı.";
        return "";
    }

    public int gecen() {
        return (int) sonuclar.stream().filter(SenaryoSonucu::gecti).count();
    }

    public List<SenaryoSonucu> kalanlar() {
        return sonuclar.stream().filter(s -> !s.gecti() && !uyariMi(s)).toList();
    }

    public List<SenaryoSonucu> uyarilar() {
        return sonuclar.stream().filter(this::uyariMi).toList();
    }

    /** (senaryo id, bulgu) çiftleri: beklenti dışı tüm ciddi bulgular, uyarı sayılanlar hariç. */
    public List<Map.Entry<String, Bulgu>> beklenmeyenDavranislar() {
        List<Map.Entry<String, Bulgu>> l = new ArrayList<>();
        for (SenaryoSonucu s : sonuclar) {
            if (uyariMi(s)) continue;
            for (Bulgu b : s.beklenmeyenDavranislar()) l.add(Map.entry(s.senaryo().id(), b));
        }
        return l;
    }

    public List<Kapsam> kapsanmayanlar() {
        return EksikTestAnalizi.kapsanmayanlar(kapsam);
    }

    /** Pipeline'ı durduracak durum: modele ulaşılamadı, kalan senaryo veya beklenmeyen davranış var mı? */
    public boolean basarili() {
        return !llmUlasilamadi && kalanlar().isEmpty() && beklenmeyenDavranislar().isEmpty() && !sonuclar.isEmpty();
    }
}
