package tk.kargo.ai;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import tk.kargo.WebSunucu;
import tk.kargo.ai.SenaryoCalistirici.Bulgu;
import tk.kargo.ai.SenaryoCalistirici.SenaryoSonucu;

/**
 * AI Agent test aşaması: gereksinimleri okur, senaryo üretir (LLM veya çevrimdışı), senaryoları taze
 * uygulama örneklerinde HTTP ile çalıştırır, eksik testleri ve beklenmeyen davranışları raporlar.
 */
public class TestAjani {
    private final Path proje;
    private final Path raporDizini;
    private final Map<String, String> ortam;
    private final Supplier<WebSunucu> sunucuFabrikasi;

    public TestAjani(Path proje, Path raporDizini, Map<String, String> ortam, Supplier<WebSunucu> sunucuFabrikasi) {
        this.proje = proje;
        this.raporDizini = raporDizini;
        this.ortam = ortam;
        this.sunucuFabrikasi = sunucuFabrikasi;
    }

    public AjanRaporu calistir() throws Exception {
        Instant bas = Instant.now();
        AjanRaporu r = new AjanRaporu();
        r.zaman = bas.toString();
        r.llmKatiMod = "true".equalsIgnoreCase(ortam.getOrDefault("AI_LLM_SIKI", ""));

        List<Gereksinim> gereksinimler = GereksinimOkuyucu.gereksinimleriOku(proje.resolve("docs/gereksinimler.md"));
        List<MevcutTest> testler = GereksinimOkuyucu.testleriTara(proje.resolve("src/test/java"));
        r.gereksinimSayisi = gereksinimler.size();
        r.mevcutTestSayisi = testler.size();

        // 1) Senaryo üretimi: her zaman deterministik taban set; LLM varsa onun senaryoları da eklenir.
        SenaryoUretici.Uretim taban = new KuralTabanliUretici().uret(gereksinimler);
        List<Senaryo> senaryolar = new ArrayList<>(taban.senaryolar());
        LlmIstemcisi llm = LlmIstemcisi.ortamdan(ortam);
        r.mod = "CEVRIMDISI";
        if (llm == null) {
            r.modNotlari.add("AI_API_KEY / AI_BASE_URL tanımlı değil: ÇEVRİMDIŞI mod (LLM kullanılmadı).");
            r.modNotlari.addAll(taban.notlar());
        } else {
            try {
                SenaryoUretici.Uretim u = denemeliUret(llm, gereksinimler, r);
                r.mod = "LLM";
                r.llmModeli = llm.model();
                r.modNotlari.addAll(u.notlar());
                r.modNotlari.add("Güvence için deterministik çevrimdışı taban senaryolar da çalıştırıldı ("
                    + taban.senaryolar().size() + ").");
                if (!r.llmKatiMod) {
                    r.modNotlari.add("LLM kaynaklı bir senaryo yalnızca beklenti uyuşmazlığıyla kalırsa UYARI sayılır "
                        + "(model hatalı beklenti üretmiş olabilir); korumalı uçta 401/403 beklerken 2xx (olası yetki açığı), 5xx/sızıntı/yığın izi her zaman başarısızlıktır. "
                        + "Katı mod için AI_LLM_SIKI=true.");
                }
                Set<String> idler = senaryolar.stream().map(Senaryo::id).collect(Collectors.toCollection(HashSet::new));
                for (Senaryo s : u.senaryolar()) {
                    String id = idler.contains(s.id()) || !s.id().startsWith("LLM") ? "LLM-" + s.id() : s.id();
                    while (!idler.add(id)) id = id + "x";
                    senaryolar.add(new Senaryo(id, s.baslik(), s.gereksinim(), s.oturum(), s.adimlar(), "llm"));
                    r.llmSenaryoSayisi++;
                }
                r.gecersizLlmCiktilari.addAll(u.gecersiz());
            } catch (Exception e) {
                // Yapılandırılmış modele ulaşılamadı: taban senaryolar rapor için koşar ama aşama kalır.
                r.llmUlasilamadi = true;
                r.modNotlari.add("LLM yapılandırıldı (" + llm.tabanUrl() + ") ancak " + DENEME_SAYISI
                    + " denemede ulaşılamadı: " + e.getMessage()
                    + " — aşama BAŞARISIZ; taban senaryolar yalnız rapor için çalıştırıldı.");
                r.modNotlari.addAll(taban.notlar());
                llm = null;
            }
        }
        r.senaryolar = senaryolar;

        // 2) Senaryoları taze uygulama örneğinde çalıştır
        SenaryoCalistirici calistirici = new SenaryoCalistirici(YetkiHaritasi.oku(proje));
        for (Senaryo s : senaryolar) {
            WebSunucu sunucu = sunucuFabrikasi.get();
            try {
                int port = sunucu.baslat(0);
                r.sonuclar.add(calistirici.calistir(s, "http://127.0.0.1:" + port));
            } finally {
                sunucu.durdur();
            }
        }

        // 3) Eksik test analizi
        String sunucuKaynagi = java.nio.file.Files.readString(proje.resolve("src/main/java/tk/kargo/WebSunucu.java"));
        r.ucNoktaSayisi = UcNoktaAnalizi.ucNoktalari(sunucuKaynagi).size();
        r.dokunulmayanUclar = UcNoktaAnalizi.dokunulmayanlar(sunucuKaynagi, UcNoktaAnalizi.entegrasyonKaynaklari(proje));
        r.kapsam = EksikTestAnalizi.analizEt(gereksinimler, testler, senaryolar);
        List<EksikTestAnalizi.Kapsam> eksik = r.kapsanmayanlar();
        if (llm != null && !eksik.isEmpty()) {
            try {
                r.eksikTestLlmYorumu = llm.yorumla("Asagidaki gereksinimler icin mevcut testlerde eslesme bulunamadi. "
                    + "Hangi test senaryolarinin eklenmesi gerektigini ve onceligi yorumla.",
                    eksik.stream().map(k -> k.gereksinim().id() + ": " + k.gereksinim().metin())
                        .collect(Collectors.joining("\n")));
            } catch (Exception e) {
                r.modNotlari.add("Eksik test için LLM yorumu alınamadı: " + e.getMessage());
            }
        }

        // 4) Başarısız senaryolar için olası neden
        int llmYorum = 0;
        for (SenaryoSonucu s : r.sonuclar) {
            if (s.gecti()) continue;
            String kural = kuralTabanliNeden(s);
            if (llm != null && llmYorum < 5) {
                llmYorum++;
                try {
                    String y = llm.yorumla("Asagidaki test senaryosu basarisiz oldu. Istek/yanit loguna bakarak olasi "
                        + "nedenleri degerlendir.", "Senaryo: " + s.senaryo().baslik() + " (" + s.senaryo().gereksinim()
                        + ")\nLog:\n" + String.join("\n", s.log()) + "\nIhlaller:\n"
                        + s.adimlar().stream().flatMap(a -> a.ihlaller().stream()).collect(Collectors.joining("\n")));
                    r.olasiNedenler.put(s.senaryo().id(), "(LLM, doğrulanmadı) " + y.strip() + "\n\n(Kural tabanlı) " + kural);
                    continue;
                } catch (Exception e) {
                    r.modNotlari.add("LLM hata yorumu alınamadı (" + s.senaryo().id() + "): " + e.getMessage());
                }
            }
            r.olasiNedenler.put(s.senaryo().id(), kural);
        }

        r.sureMs = Duration.between(bas, Instant.now()).toMillis();
        RaporYazici.yaz(r, raporDizini);
        return r;
    }

    private static final int DENEME_SAYISI = 3;

    /** Senaryo isteğini en çok DENEME_SAYISI kez dener; her denemeden sonra bekleme süresi uzar. */
    private SenaryoUretici.Uretim denemeliUret(LlmIstemcisi llm, List<Gereksinim> gereksinimler, AjanRaporu r)
            throws Exception {
        long bekleme = Long.parseLong(ortam.getOrDefault("AI_BEKLEME_MS", "5000"));
        for (int deneme = 1; ; deneme++) {
            try {
                return llm.uret(gereksinimler);
            } catch (Exception e) {
                if (deneme == DENEME_SAYISI) throw e;
                r.modNotlari.add("LLM denemesi " + deneme + " başarısız: " + e.getMessage());
                Thread.sleep(bekleme * deneme);
            }
        }
    }

    /** Bulgu türlerine ve durum kodlarına göre kural tabanlı olası neden değerlendirmesi. */
    static String kuralTabanliNeden(SenaryoSonucu s) {
        Set<String> nedenler = new java.util.LinkedHashSet<>();
        for (Bulgu b : s.bulgular()) {
            switch (b.tur()) {
                case "SUNUCU_HATASI" -> nedenler.add("İşlenmeyen istisna: WebSunucu.isle genel catch bloğu 500 üretiyor; "
                    + "girdi doğrulaması eksik veya beklenmeyen bir null/durum var. Sunucu logunda istisnayı arayın.");
                case "SIZINTI" -> nedenler.add("Yanıt gizli/kişisel veri içeriyor: maskeleme (KisiselBilgiMaskeleyici) veya "
                    + "yanıt alanları (kargoOzeti/hesapOzeti) gözden geçirilmeli.");
                case "YIGIN_IZI" -> nedenler.add("Hata gövdesi iç ayrıntı (sınıf/istisna adı) taşıyor; hata mesajları "
                    + "istisna.getMessage() yerine sabit metin olmalı.");
                case "JSON_DEGIL" -> nedenler.add("API JSON yerine başka içerik döndürdü: yanıt yazan kodu inceleyin.");
                case "ISTEK_HATASI" -> nedenler.add("İstek yapılamadı: sunucu kapanmış, zaman aşımı veya oturum açılamadı; "
                    + "hazır hesap parolaları değişmiş olabilir.");
                case "YETKI_ACIGI" -> nedenler.add("Olası yetki açığı: reddedilmesi beklenen istek kabul edildi; "
                    + "oturum/rol kontrolünü inceleyin. " + b.ayrinti());
                case "BEKLENMEYEN_KOD" -> nedenler.add(kodNedeni(b.ayrinti()));
                default -> nedenler.add("Yanıt alanı beklentiyle uyuşmuyor: iş kuralı (ücret, bakiye, durum geçişi) "
                    + "değişmiş veya gereksinim/senaryo güncel değil. " + b.ayrinti());
            }
        }
        return nedenler.isEmpty() ? "Belirlenemedi." : String.join(" ", nedenler);
    }

    private static String kodNedeni(String ayrinti) {
        if (ayrinti.contains("gelen 200") || ayrinti.contains("gelen 201")) {
            return "Geçersiz/yetkisiz istek kabul edilmiş: doğrulama veya yetki kontrolü eksik olabilir.";
        }
        if (ayrinti.contains("gelen 401") || ayrinti.contains("gelen 403")) {
            return "Yetki reddedildi: oturum/rol beklentisi uyuşmuyor veya yetki kuralı değişti.";
        }
        if (ayrinti.contains("gelen 404")) {
            return "Uç nokta veya kaynak bulunamadı: rota değişmiş ya da test verisi (takip/sipariş numarası) farklı.";
        }
        if (ayrinti.contains("gelen 409") || ayrinti.contains("gelen 400")) {
            return "İş kuralı hatası: durum çakışması (409) ile geçersiz girdi (400) ayrımı beklentiyle uyuşmuyor.";
        }
        return "Beklenen ve gelen durum kodu farklı: " + ayrinti;
    }
}
