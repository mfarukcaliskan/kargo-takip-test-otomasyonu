package tk.kargo.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tk.kargo.HesapServisi;
import tk.kargo.KargoSistemi;
import tk.kargo.WebSunucu;
import tk.kargo.ai.SenaryoCalistirici.SenaryoSonucu;

/**
 * Ajan mantığının doğrulaması: ayrıştırma, şema doğrulama, çevrimdışı üretici, LLM istemcisi (sahte sunucu),
 * hata tespiti ve raporlama. Gerçek LLM gerekmez.
 */
class AjanMantikIT {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path PROJE = Path.of(System.getProperty("basedir", ".")).toAbsolutePath().normalize();

    private final List<HttpServer> sunucular = new ArrayList<>();

    @AfterEach
    void kapat() {
        sunucular.forEach(s -> s.stop(0));
    }

    /** İstek yolunu ve gövdesini yakalayan, verilen işlevle yanıt veren sahte HTTP sunucusu. */
    private record Yakalanan(String yol, String yetki, String govde) {}

    private String sahteSunucu(List<Yakalanan> kayit, Function<Yakalanan, Object[]> yanit) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", ex -> {
            String govde = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Yakalanan y = new Yakalanan(ex.getRequestURI().getPath(),
                ex.getRequestHeaders().getFirst("Authorization"), govde);
            kayit.add(y);
            Object[] r = yanit.apply(y);
            byte[] b = ((String) r[1]).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", r.length > 2 ? (String) r[2] : "application/json");
            ex.sendResponseHeaders((int) r[0], b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        s.start();
        sunucular.add(s);
        return "http://127.0.0.1:" + s.getAddress().getPort();
    }

    private static String sohbetYaniti(String icerik) {
        ObjectNode kok = JSON.createObjectNode();
        kok.putArray("choices").addObject().putObject("message").put("role", "assistant").put("content", icerik);
        return kok.toString();
    }

    private static final String GECERLI_SENARYO = """
        {"id":"LLM-01","baslik":"Saglik ucu","gereksinim":"FR-21","oturum":"anonim",
         "adimlar":[{"yontem":"GET","yol":"/api/saglik","beklenenKod":200,"beklenenAlanlar":{"/durum":"UP"}}]}""";

    // ------------------------------------------------------------------ okuyucu

    @Test
    void gereksinimDosyasiAyristirilir() throws Exception {
        List<Gereksinim> g = GereksinimOkuyucu.gereksinimleriOku(PROJE.resolve("docs/gereksinimler.md"));
        assertThat(g).hasSizeGreaterThanOrEqualTo(20);
        assertThat(g.get(0).id()).isEqualTo("FR-01");
        assertThat(g.get(0).anahtarlar()).contains("ucret");
        assertThat(g.get(0).metin()).contains("50 TL").contains("15 TL");
        assertThat(g).extracting(Gereksinim::id).doesNotHaveDuplicates();
    }

    @Test
    void testAdlariAyristirilirVeAjanPaketiHaricTutulur() throws Exception {
        List<MevcutTest> t = GereksinimOkuyucu.testleriAyristir("""
            class OrnekTest {
                @BeforeEach void hazirla() {}
                @Test
                void sepetBosIkenSiparisReddedilir() {}
                @Test @DisplayName("x") void ikinci() {}
                void yardimci() {}
            }""", "OrnekTest.java");
        assertThat(t).extracting(MevcutTest::metot).containsExactly("sepetBosIkenSiparisReddedilir", "ikinci");
        assertThat(t.get(0).sinif()).isEqualTo("OrnekTest");

        List<MevcutTest> gercek = GereksinimOkuyucu.testleriTara(PROJE.resolve("src/test/java"));
        assertThat(gercek).isNotEmpty();
        assertThat(gercek).noneMatch(x -> x.dosya().contains("/ai/"));
    }

    // ------------------------------------------------------------------ şema doğrulama

    @Test
    void gecerliSenaryoAyristirilirKodCitiVeAciklamaTolereEdilir() {
        String ham = "Iste senaryolar:\n```json\n[" + GECERLI_SENARYO + "]\n```\nBitti.";
        SenaryoAyristirici.Sonuc s = SenaryoAyristirici.ayristir(ham, "llm", Set.of("FR-21"));
        assertThat(s.gecersiz()).isEmpty();
        assertThat(s.gecerli()).hasSize(1);
        Senaryo sn = s.gecerli().get(0);
        assertThat(sn.kaynak()).isEqualTo("llm");
        assertThat(sn.adimlar().get(0).beklenenAlanlar()).containsEntry("/durum", "UP");
    }

    @Test
    void semayaUymayanSenaryolarGecersizSayilirVeNedenleriYazilir() {
        String ham = "[" + GECERLI_SENARYO + ","
            + "{\"id\":\"A\",\"baslik\":\"b\",\"gereksinim\":\"FR-21\",\"adimlar\":[{\"yontem\":\"PUT\",\"yol\":\"/api/saglik\",\"beklenenKod\":200}]},"
            + "{\"id\":\"B\",\"baslik\":\"b\",\"gereksinim\":\"FR-21\",\"adimlar\":[{\"yontem\":\"GET\",\"yol\":\"http://evil.example/x\",\"beklenenKod\":200}]},"
            + "{\"id\":\"C\",\"baslik\":\"b\",\"gereksinim\":\"FR-21\",\"adimlar\":[{\"yontem\":\"GET\",\"yol\":\"/api/saglik\",\"beklenenKod\":99}]},"
            + "{\"id\":\"D\",\"baslik\":\"b\",\"gereksinim\":\"FR-999\",\"adimlar\":[{\"yontem\":\"GET\",\"yol\":\"/api/saglik\",\"beklenenKod\":200}]},"
            + "{\"id\":\"E\",\"baslik\":\"b\",\"gereksinim\":\"FR-21\",\"oturum\":\"root\",\"adimlar\":[{\"yontem\":\"GET\",\"yol\":\"/a\",\"beklenenKod\":200}]},"
            + "{\"id\":\"F\",\"gereksinim\":\"FR-21\",\"adimlar\":[]},"
            + "{\"id\":\"LLM-01\",\"baslik\":\"yinelenen\",\"gereksinim\":\"FR-21\",\"adimlar\":[{\"yontem\":\"GET\",\"yol\":\"/api/saglik\",\"beklenenKod\":200}]},"
            + "\"duz metin\"]";
        SenaryoAyristirici.Sonuc s = SenaryoAyristirici.ayristir(ham, "llm", Set.of("FR-21"));
        assertThat(s.gecerli()).extracting(Senaryo::id).containsExactly("LLM-01");
        assertThat(s.gecersiz()).hasSize(8);
        assertThat(String.join("\n", s.gecersiz())).contains("yontem geçersiz").contains("göreli ve güvenli")
            .contains("beklenenKod").contains("bilinmeyen gereksinim").contains("oturum geçersiz")
            .contains("adimlar boş").contains("yinelenen id");
    }

    @Test
    void jsonOlmayanVeDiziOlmayanCiktiGecersizdir() {
        assertThat(SenaryoAyristirici.ayristir("Maalesef yapamam.", "llm", null).gecersiz()).hasSize(1);
        assertThat(SenaryoAyristirici.ayristir("{\"id\":\"x\"}", "llm", null).gecersiz())
            .containsExactly("Çıktı bir JSON dizisi değil.");
        assertThat(SenaryoAyristirici.ayristir("[{bozuk", "llm", null).gecerli()).isEmpty();
    }

    // ------------------------------------------------------------------ çevrimdışı üretici

    @Test
    void cevrimdisiUreticiDeterministikVeSemayaUygundur() throws Exception {
        List<Gereksinim> g = GereksinimOkuyucu.gereksinimleriOku(PROJE.resolve("docs/gereksinimler.md"));
        SenaryoUretici.Uretim a = new KuralTabanliUretici().uret(g);
        SenaryoUretici.Uretim b = new KuralTabanliUretici().uret(g);
        assertThat(a.mod()).isEqualTo("CEVRIMDISI");
        assertThat(a.senaryolar()).isEqualTo(b.senaryolar()).hasSizeGreaterThanOrEqualTo(30);
        assertThat(a.senaryolar()).extracting(Senaryo::id).doesNotHaveDuplicates();
        // JSON'a yazıp şema doğrulamasından geçirince hiçbiri düşmemeli
        SenaryoAyristirici.Sonuc kontrol = SenaryoAyristirici.ayristir(
            SenaryoAyristirici.jsonaCevir(a.senaryolar()), "cevrimdisi",
            g.stream().map(Gereksinim::id).collect(java.util.stream.Collectors.toSet()));
        assertThat(kontrol.gecersiz()).isEmpty();
        assertThat(kontrol.gecerli()).hasSameSizeAs(a.senaryolar());
        // sınır değerler
        assertThat(a.senaryolar()).extracting(Senaryo::id).contains("UCRET-02", "UCRET-03", "AGIRLIK-01");
    }

    @Test
    void gereksinimDosyasindaOlmayanMaddeninSenaryosuUretilmez() {
        SenaryoUretici.Uretim u = new KuralTabanliUretici()
            .uret(List.of(new Gereksinim("FR-21", List.of(), "saglik")));
        assertThat(u.senaryolar()).isNotEmpty().allMatch(s -> s.gereksinim().equals("FR-21"));
    }

    // ------------------------------------------------------------------ LLM istemcisi

    @Test
    void ortamdanIstemciYalnizcaAnahtarVeyaUrlVarsaKurulur() {
        assertThat(LlmIstemcisi.ortamdan(Map.of())).isNull();
        assertThat(LlmIstemcisi.ortamdan(Map.of("AI_API_KEY", "  ", "AI_BASE_URL", ""))).isNull();
        LlmIstemcisi groq = LlmIstemcisi.ortamdan(Map.of("AI_API_KEY", "k"));
        assertThat(groq.tabanUrl()).isEqualTo(LlmIstemcisi.VARSAYILAN_URL);
        assertThat(groq.model()).isEqualTo(LlmIstemcisi.VARSAYILAN_MODEL);
        LlmIstemcisi ollama = LlmIstemcisi.ortamdan(Map.of("AI_BASE_URL", "http://localhost:11434/v1/", "AI_MODEL", "llama3"));
        assertThat(ollama.tabanUrl()).isEqualTo("http://localhost:11434/v1");
        assertThat(ollama.model()).isEqualTo("llama3");
    }

    @Test
    void llmIstemcisiChatCompletionsCagirirVeCiktiyiDogrular() throws Exception {
        List<Yakalanan> kayit = new CopyOnWriteArrayList<>();
        String cevap = "```json\n[" + GECERLI_SENARYO + ",{\"id\":\"BOZUK\",\"adimlar\":\"yok\"}]\n```";
        String taban = sahteSunucu(kayit, y -> new Object[]{200, sohbetYaniti(cevap)});
        LlmIstemcisi llm = LlmIstemcisi.ortamdan(Map.of("AI_BASE_URL", taban + "/v1", "AI_API_KEY", "gizli-anahtar",
            "AI_MODEL", "test-modeli"));
        List<Gereksinim> g = List.of(new Gereksinim("FR-21", List.of(), "Saglik ucu calisir."));

        SenaryoUretici.Uretim u = llm.uret(g);

        assertThat(u.mod()).isEqualTo("LLM");
        assertThat(u.senaryolar()).extracting(Senaryo::id).containsExactly("LLM-01");
        assertThat(u.gecersiz()).hasSize(1).first().asString().contains("BOZUK");
        assertThat(kayit).hasSize(1);
        assertThat(kayit.get(0).yol()).isEqualTo("/v1/chat/completions");
        assertThat(kayit.get(0).yetki()).isEqualTo("Bearer gizli-anahtar");
        JsonNode istek = JSON.readTree(kayit.get(0).govde());
        assertThat(istek.get("model").asText()).isEqualTo("test-modeli");
        assertThat(istek.at("/messages/0/role").asText()).isEqualTo("system");
        assertThat(istek.at("/messages/1/content").asText()).contains("FR-21: Saglik ucu calisir.");
    }

    @Test
    void llmHttpHatasiIstisnaFirlatir() throws Exception {
        String taban = sahteSunucu(new CopyOnWriteArrayList<>(), y -> new Object[]{429, "{\"error\":\"rate limit\"}"});
        LlmIstemcisi llm = new LlmIstemcisi(taban, "k", "m", java.time.Duration.ofSeconds(5));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> llm.sohbet("s", "u"))
            .hasMessageContaining("LLM HTTP 429");
    }

    // ------------------------------------------------------------------ ajanın tamamı

    private static TestAjani ajan(Path rapor, Map<String, String> ortam) {
        return new TestAjani(PROJE, rapor, ortam, () -> new WebSunucu(new KargoSistemi(), new HesapServisi()));
    }

    @Test
    void anahtarYoksaCevrimdisiModdaCalisirVeRaporAcikcaBelirtir(@TempDir Path tmp) throws Exception {
        AjanRaporu r = ajan(tmp, Map.of()).calistir();
        assertThat(r.mod).isEqualTo("CEVRIMDISI");
        assertThat(r.basarili()).as(RaporYazici.markdown(r)).isTrue();
        String md = Files.readString(tmp.resolve("ai-agent-report.md"));
        assertThat(md).contains("ÇEVRİMDIŞI").contains("LLM kullanılmadı").contains("Üretilen senaryo");
        JsonNode js = JSON.readTree(Files.readString(tmp.resolve("ai-agent-report.json")));
        assertThat(js.get("mod").asText()).isEqualTo("CEVRIMDISI");
        assertThat(js.get("uretilenSenaryo").asInt()).isEqualTo(r.senaryolar.size());
        assertThat(js.get("kalan").asInt()).isZero();
        assertThat(js.get("kapsam").isArray()).isTrue();
    }

    @Test
    void llmModundaSenaryolarCalisirGecersizOlanlarRaporlanir(@TempDir Path tmp) throws Exception {
        String hataliBeklenti = "{\"id\":\"LLM-02\",\"baslik\":\"Yanlis beklenti\",\"gereksinim\":\"FR-21\","
            + "\"adimlar\":[{\"yontem\":\"GET\",\"yol\":\"/api/saglik\",\"beklenenKod\":404}]}";
        String cevap = "[" + GECERLI_SENARYO + "," + hataliBeklenti + ",{\"id\":\"LLM-03\"}]";
        List<Yakalanan> kayit = new CopyOnWriteArrayList<>();
        String taban = sahteSunucu(kayit, y -> y.govde().contains("test analistisin")
            ? new Object[]{200, sohbetYaniti("1. Olası neden: beklenti hatalı.")}
            : new Object[]{200, sohbetYaniti(cevap)});

        AjanRaporu r = ajan(tmp, Map.of("AI_BASE_URL", taban + "/v1", "AI_API_KEY", "k", "AI_MODEL", "sahte")).calistir();

        assertThat(r.mod).isEqualTo("LLM");
        assertThat(r.llmSenaryoSayisi).isEqualTo(2);
        assertThat(r.gecersizLlmCiktilari).hasSize(1);
        // yalnızca beklenti uyuşmazlığı olan LLM senaryosu UYARI sayılır, pipeline durmaz
        assertThat(r.uyarilar()).extracting(s -> s.senaryo().id()).containsExactly("LLM-02");
        assertThat(r.kalanlar()).isEmpty();
        assertThat(r.basarili()).isTrue();
        assertThat(r.olasiNedenler.get("LLM-02")).contains("(LLM, doğrulanmadı)").contains("beklenti hatalı");
        String md = Files.readString(tmp.resolve("ai-agent-report.md"));
        assertThat(md).contains("LLM (sahte)").contains("geçersiz sayılan senaryolar").contains("UYARI");
    }

    @Test
    void llmKatiModdaBeklentiUyusmazligiPipelineiDurdurur(@TempDir Path tmp) throws Exception {
        String hataliBeklenti = "[{\"id\":\"LLM-02\",\"baslik\":\"Yanlis beklenti\",\"gereksinim\":\"FR-21\","
            + "\"adimlar\":[{\"yontem\":\"GET\",\"yol\":\"/api/saglik\",\"beklenenKod\":404}]}]";
        String taban = sahteSunucu(new CopyOnWriteArrayList<>(), y -> new Object[]{200, sohbetYaniti(hataliBeklenti)});
        AjanRaporu r = ajan(tmp, Map.of("AI_BASE_URL", taban, "AI_LLM_SIKI", "true")).calistir();
        assertThat(r.kalanlar()).extracting(s -> s.senaryo().id()).containsExactly("LLM-02");
        assertThat(r.basarili()).isFalse();
    }

    @Test
    void modeleUcDenemedeUlasilamazsaAsamaKirmiziOlurAmaRaporYazilir(@TempDir Path tmp) throws Exception {
        List<Yakalanan> kayit = new CopyOnWriteArrayList<>();
        String taban = sahteSunucu(kayit, y -> new Object[]{500, "{\"error\":\"boom\"}"});
        AjanRaporu r = ajan(tmp, Map.of("AI_BASE_URL", taban, "AI_API_KEY", "k", "AI_BEKLEME_MS", "0")).calistir();

        assertThat(kayit).hasSize(3);
        assertThat(r.basarili()).isFalse();
        assertThat(r.sonuclar).isNotEmpty();
        assertThat(String.join(" ", r.modNotlari)).contains("3 denemede").contains("LLM HTTP 500");
        assertThat(Files.readString(tmp.resolve("ai-agent-report.md"))).contains("BAŞARISIZ").contains("ulaşılamadı");
    }

    @Test
    void modelUcuncuDenemedeCevapVerirseAsamaGecer(@TempDir Path tmp) throws Exception {
        List<Yakalanan> kayit = new CopyOnWriteArrayList<>();
        String taban = sahteSunucu(kayit, y -> kayit.size() < 3
            ? new Object[]{429, "{\"error\":\"rate limit\"}"}
            : new Object[]{200, sohbetYaniti("[" + GECERLI_SENARYO + "]")});
        AjanRaporu r = ajan(tmp, Map.of("AI_BASE_URL", taban, "AI_BEKLEME_MS", "0")).calistir();

        assertThat(kayit).hasSize(3);
        assertThat(r.mod).isEqualTo("LLM");
        assertThat(r.llmSenaryoSayisi).isEqualTo(1);
        assertThat(r.basarili()).as(RaporYazici.markdown(r)).isTrue();
    }

    private AjanRaporu modelSenaryosuSonucu(int sunucuKodu, String govde, int beklenenKod, String... tur) throws Exception {
        return modelSenaryosuSonucu("/api/saglik", sunucuKodu, govde, beklenenKod, tur);
    }

    private AjanRaporu modelSenaryosuSonucu(String yol, int sunucuKodu, String govde, int beklenenKod, String... tur)
            throws Exception {
        String taban = sahteSunucu(new CopyOnWriteArrayList<>(), y -> tur.length == 0
            ? new Object[]{sunucuKodu, govde} : new Object[]{sunucuKodu, govde, tur[0]});
        Senaryo s = new Senaryo("LLM-50", "b", "FR-21", "anonim",
            List.of(adim("GET", yol, beklenenKod)), "llm");
        AjanRaporu r = new AjanRaporu();
        r.sonuclar.add(new SenaryoCalistirici(YetkiHaritasi.oku(PROJE)).calistir(s, taban));
        return r;
    }

    @Test
    void modelSenaryosundaSunucuHatasiBeklenseBileKirmizidir() throws Exception {
        assertThat(modelSenaryosuSonucu(500, "{\"hata\":\"x\"}", 500).basarili()).isFalse();
        assertThat(modelSenaryosuSonucu(500, "{\"hata\":\"x\"}", 200).basarili()).isFalse();
    }

    @Test
    void modelSenaryosundaJsonOlmayanApiCevabiKirmizidir() throws Exception {
        assertThat(modelSenaryosuSonucu(200, "duz metin", 200, "text/plain").basarili()).isFalse();
    }

    @Test
    void modelSenaryosundakiSizintiKirmizidir() throws Exception {
        AjanRaporu r = modelSenaryosuSonucu(200, "{\"cerez\":\"TKOTURUM\"}", 200);
        assertThat(r.uyarilar()).isEmpty();
        assertThat(r.basarili()).isFalse();
    }

    @Test
    void yanlisBeklentiIleSunucuHatasiBirlikteyseKirmizidir() throws Exception {
        String taban = sahteSunucu(new CopyOnWriteArrayList<>(), y -> y.yol().equals("/api/a")
            ? new Object[]{200, "{}"} : new Object[]{500, "{\"hata\":\"x\"}"});
        Senaryo s = new Senaryo("LLM-51", "b", "FR-21", "anonim",
            List.of(adim("GET", "/api/a", 404), adim("GET", "/api/b", 200)), "llm");
        AjanRaporu r = new AjanRaporu();
        r.sonuclar.add(new SenaryoCalistirici(YetkiHaritasi.oku(PROJE)).calistir(s, taban));

        assertThat(r.sonuclar.get(0).bulgular()).extracting(SenaryoCalistirici.Bulgu::tur)
            .contains("SUNUCU_HATASI", "BEKLENMEYEN_KOD");
        assertThat(r.uyarilar()).isEmpty();
        assertThat(r.basarili()).isFalse();
    }

    @Test
    void modelRetBeklerkenBasariGelirseYetkiAcigiKirmizidir() throws Exception {
        for (int beklenen : new int[]{401, 403}) {
            AjanRaporu r = modelSenaryosuSonucu("/api/ben", 200, "{}", beklenen);
            assertThat(r.uyarilar()).isEmpty();
            assertThat(r.basarili()).isFalse();
            assertThat(TestAjani.kuralTabanliNeden(r.sonuclar.get(0))).contains("yetki açığı");
        }
    }

    @Test
    void korumaliUcListesiWebSunucuKaynagindanOkunur() throws Exception {
        YetkiHaritasi y = YetkiHaritasi.oku(PROJE);
        for (String[] u : new String[][]{{"GET", "/api/ben"}, {"GET", "/api/ben?x=1"}, {"DELETE", "/api/sepet/1"}, {"POST", "/api/siparis"},
                {"POST", "/api/gorevli/kargolar/TK-1001/ilerlet"}, {"POST", "/api/yonetici/bakiye"}}) {
            assertThat(y.korumali(u[0], u[1])).as(u[0] + " " + u[1]).isTrue();
        }
        for (String[] u : new String[][]{{"GET", "/api/saglik"}, {"GET", "/api/urunler?ara=x"}, {"POST", "/api/giris"},
                {"POST", "/api/cikis"}, {"GET", "/api/takip/TK-1001?kod=1"}}) {
            assertThat(y.korumali(u[0], u[1])).as(u[0] + " " + u[1]).isFalse();
        }
    }

    @Test
    void korumaliUcBulunamazsaKuralSessizceKapanmazHataVerir() {
        assertThatThrownBy(() -> YetkiHaritasi.kaynaktan("class Bos {}")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void herkeseAcikUctaRetBeklentisiUyariKalir() throws Exception {
        for (int beklenen : new int[]{401, 403}) {
            AjanRaporu r = modelSenaryosuSonucu("/api/saglik", 200, "{}", beklenen);
            assertThat(r.uyarilar()).hasSize(1);
            assertThat(r.basarili()).isTrue();
        }
    }

    @Test
    void retKoduKarisikligiUyariKalir() throws Exception {
        for (int[] k : new int[][]{{401, 403}, {403, 401}}) {
            AjanRaporu r = modelSenaryosuSonucu("/api/ben", k[1], "{\"hata\":\"x\"}", k[0]);
            assertThat(r.uyarilar()).hasSize(1);
            assertThat(r.basarili()).isTrue();
        }
    }

    @Test
    void modelinYanlisKodBeklentisiUyariKalir() throws Exception {
        AjanRaporu r = modelSenaryosuSonucu(200, "{}", 404);
        assertThat(r.uyarilar()).hasSize(1);
        assertThat(r.basarili()).isTrue();
    }

    @Test
    void dusunmeAyariVerilirseIstegeEklenirVerilmezseEklenmez() throws Exception {
        List<Yakalanan> kayit = new CopyOnWriteArrayList<>();
        String taban = sahteSunucu(kayit, y -> new Object[]{200, sohbetYaniti("tamam")});
        LlmIstemcisi.ortamdan(Map.of("AI_BASE_URL", taban, "AI_MODEL", "llama3")).sohbet("s", "u");
        LlmIstemcisi.ortamdan(Map.of("AI_BASE_URL", taban, "AI_REASONING_EFFORT", "none")).sohbet("s", "u");
        assertThat(JSON.readTree(kayit.get(0).govde()).has("reasoning_effort")).isFalse();
        assertThat(JSON.readTree(kayit.get(1).govde()).get("reasoning_effort").asText()).isEqualTo("none");
    }

    @Test
    void modelSenaryosuYoksaRaporUyarir(@TempDir Path tmp) throws Exception {
        AjanRaporu cevrimdisi = ajan(tmp, Map.of()).calistir();
        assertThat(cevrimdisi.llmUyarisi()).contains("Dil modeli kullanılmadı");
        assertThat(RaporYazici.markdown(cevrimdisi)).contains("**UYARI:** Dil modeli kullanılmadı");

        String taban = sahteSunucu(new CopyOnWriteArrayList<>(), y -> new Object[]{200, sohbetYaniti("JSON degil")});
        AjanRaporu bos = ajan(tmp, Map.of("AI_BASE_URL", taban)).calistir();
        assertThat(bos.llmUyarisi()).contains("geçerli senaryo alınamadı");

        String iyi = sahteSunucu(new CopyOnWriteArrayList<>(),
            y -> new Object[]{200, sohbetYaniti("[" + GECERLI_SENARYO + "]")});
        AjanRaporu dolu = ajan(tmp, Map.of("AI_BASE_URL", iyi)).calistir();
        assertThat(dolu.llmUyarisi()).isEmpty();
        assertThat(RaporYazici.markdown(dolu)).doesNotContain("**UYARI:**");
    }

    @Test
    void gecersizAlanAdiTasiyanLlmSenaryosuCalistirilmadanElenir() {
        String bozuk = "[{\"id\":\"LLM-09\",\"baslik\":\"b\",\"gereksinim\":\"FR-21\",\"adimlar\":[{\"yontem\":\"GET\","
            + "\"yol\":\"/api/saglik\",\"beklenenKod\":200,\"beklenenAlanlar\":{\"isaretci\":\"true\"}}]}]";
        SenaryoAyristirici.Sonuc s = SenaryoAyristirici.ayristir(bozuk, "llm", java.util.Set.of("FR-21"));
        assertThat(s.gecerli()).isEmpty();
        assertThat(s.gecersiz()).hasSize(1).first().asString().contains("isaretci");
    }

    @Test
    void senaryoIstegiJsonModuYuksekSinirVeDusukDusunmeIleGiderBitisNedeniNotaYazilir() throws Exception {
        List<Yakalanan> kayit = new CopyOnWriteArrayList<>();
        String cevap = JSON.writeValueAsString(Map.of("choices", List.of(Map.of(
            "finish_reason", "length", "message", Map.of("content", "{\"senaryolar\":[" + GECERLI_SENARYO + "]}")))));
        String taban = sahteSunucu(kayit, y -> new Object[]{200, cevap});
        LlmIstemcisi llm = LlmIstemcisi.ortamdan(Map.of("AI_BASE_URL", taban, "AI_MODEL", "openai/gpt-oss-120b"));

        SenaryoUretici.Uretim u = llm.uret(List.of(new Gereksinim("FR-21", List.of(), "Saglik ucu calisir.")));
        llm.sohbet("s", "u");

        JsonNode istek = JSON.readTree(kayit.get(0).govde());
        assertThat(istek.at("/response_format/type").asText()).isEqualTo("json_object");
        assertThat(istek.get("max_completion_tokens").asInt()).isGreaterThanOrEqualTo(4000);
        assertThat(istek.get("reasoning_effort").asText()).isEqualTo("low");
        assertThat(istek.at("/messages/0/content").asText()).contains("\"senaryolar\"");
        assertThat(JSON.readTree(kayit.get(1).govde()).has("response_format")).isFalse();
        assertThat(u.senaryolar()).extracting(Senaryo::id).containsExactly("LLM-01");
        assertThat(String.join(" ", u.notlar())).contains("finish_reason: length");
    }

    @Test
    void doldurulamayanYolDegiskeniIstekHatasiDegilBeklentiUyusmazligidir() throws Exception {
        List<Yakalanan> kayit = new CopyOnWriteArrayList<>();
        String taban = sahteSunucu(kayit, y -> new Object[]{200, "{}"});
        Senaryo s = new Senaryo("LLM-09", "b", "FR-13", "anonim",
            List.of(adim("POST", "/api/gorevli/siparisler/{S-001}/kabul", 200)), "llm");

        SenaryoSonucu sonuc = new SenaryoCalistirici(YetkiHaritasi.oku(PROJE)).calistir(s, taban);

        assertThat(sonuc.gecti()).isFalse();
        assertThat(sonuc.bulgular()).extracting(SenaryoCalistirici.Bulgu::tur).containsExactly("BEKLENTI");
        assertThat(kayit).isEmpty();
    }

    @Test
    void modelinYasakMetinBeklentisiUyariKuralTabanlininkiHatadir() throws Exception {
        String taban = sahteSunucu(new CopyOnWriteArrayList<>(), y -> new Object[]{200, "{\"ad\":\"Kulaklik\"}"});
        List<Senaryo.Adim> adimlar = List.of(new Senaryo.Adim("GET", "/api/x", null, 200, null, null,
            List.of("Kulaklik"), ""));

        SenaryoSonucu model = new SenaryoCalistirici(YetkiHaritasi.oku(PROJE)).calistir(
            new Senaryo("LLM-1", "b", "FR-07", "anonim", adimlar, "llm"), taban);
        SenaryoSonucu kural = new SenaryoCalistirici(YetkiHaritasi.oku(PROJE)).calistir(
            new Senaryo("K-1", "b", "FR-07", "anonim", adimlar, "cevrimdisi"), taban);

        assertThat(model.bulgular()).extracting(SenaryoCalistirici.Bulgu::tur).containsExactly("BEKLENTI");
        assertThat(kural.bulgular()).extracting(SenaryoCalistirici.Bulgu::tur).containsExactly("SIZINTI");
        AjanRaporu r = new AjanRaporu();
        assertThat(r.uyariMi(model)).isTrue();
        assertThat(r.uyariMi(kural)).isFalse();
    }

    @Test
    void bozukAdresliSenaryoCalistirilmadanElenir() {
        String sablon = "[{\"id\":\"LLM-1\",\"baslik\":\"b\",\"gereksinim\":\"FR-21\",\"adimlar\":[{\"yontem\":\"GET\","
            + "\"yol\":\"%s\",\"beklenenKod\":200}]}]";
        assertThat(SenaryoAyristirici.ayristir(sablon.formatted("/api/urunler?ara=%"), "llm",
            java.util.Set.of("FR-21")).gecerli()).isEmpty();
        assertThat(SenaryoAyristirici.ayristir(sablon.formatted("/api/x/{kod}?ara=%20"), "llm",
            java.util.Set.of("FR-21")).gecerli()).hasSize(1);
    }

    @Test
    void sicaklikSifirGonderilir() throws Exception {
        List<Yakalanan> kayit = new CopyOnWriteArrayList<>();
        String taban = sahteSunucu(kayit, y -> new Object[]{200, sohbetYaniti("tamam")});
        LlmIstemcisi.ortamdan(Map.of("AI_BASE_URL", taban)).sohbet("s", "u");
        assertThat(JSON.readTree(kayit.get(0).govde()).get("temperature").asDouble()).isZero();
    }

    @Test
    void testlerinDokunmadigiUcNoktaEksikTestOlarakListelenir() {
        String sunucu = """
            rota("GET", "/api/saglik", this::a);
            rota("POST", "/api/gorevli/siparisler/([A-Za-z0-9-]+)/kabul", this::b);
            rota("POST", "/api/gorevli/siparisler/([A-Za-z0-9-]+)/red", this::c);
            rota("DELETE", "/api/sepet/([0-9]+)", this::d);
            rota("GET", "/api/urunler", this::e);
            """;
        String test = """
            i.get("/api/urunler?ara=" + kodla(x));
            g.post("/api/gorevli/siparisler/" + siparis.getNo() + "/kabul");
            m.delete("/api/sepet/" + id);
            i.post("/api/saglik");
            """;
        assertThat(UcNoktaAnalizi.ucNoktalari(sunucu)).hasSize(5);
        assertThat(UcNoktaAnalizi.dokunulmayanlar(sunucu, List.of(test)))
            .containsExactly("GET /api/saglik", "POST /api/gorevli/siparisler/{..}/red");
    }

    // ------------------------------------------------------------------ hata tespiti

    @Test
    void calistiriciBeklenmeyenDavranislariTespitEder() throws Exception {
        String taban = sahteSunucu(new CopyOnWriteArrayList<>(), y -> {
            if (y.yol().equals("/api/patlayan")) {
                return new Object[]{500, "{\"hata\":\"java.lang.NullPointerException at tk.kargo.WebSunucu.isle(WebSunucu.java:1)\"}"};
            }
            if (y.yol().equals("/api/sizdiran")) {
                return new Object[]{200, "{\"alici\":\"Taha\",\"telefon\":\"05000000001\"}"};
            }
            if (y.yol().equals("/api/html")) {
                return new Object[]{200, "<html>hata</html>", "text/html"};
            }
            return new Object[]{200, "{\"ok\":true}"};
        });
        Senaryo s = new Senaryo("T-1", "tespit", "FR-23", "anonim", List.of(
            adim("GET", "/api/patlayan", 400), adim("GET", "/api/sizdiran", 200),
            adim("GET", "/api/html", 200), adim("GET", "/api/normal", 404)), "cevrimdisi");

        SenaryoSonucu sonuc = new SenaryoCalistirici(YetkiHaritasi.oku(PROJE)).calistir(s, taban);

        assertThat(sonuc.gecti()).isFalse();
        assertThat(sonuc.bulgular()).extracting(SenaryoCalistirici.Bulgu::tur)
            .contains("SUNUCU_HATASI", "YIGIN_IZI", "SIZINTI", "BEKLENMEYEN_KOD");
        assertThat(sonuc.beklenmeyenDavranislar()).isNotEmpty();
        assertThat(TestAjani.kuralTabanliNeden(sonuc)).contains("istisna").contains("maskeleme");
    }

    @Test
    void calistiriciDegiskenYakalarVeBaslikKontroluYapar() throws Exception {
        String taban = sahteSunucu(new CopyOnWriteArrayList<>(), y -> y.yol().equals("/api/kod")
            ? new Object[]{200, "{\"kod\":\"123456\"}"}
            : new Object[]{200, "{\"gelen\":\"" + y.yol() + "\"}"});
        Senaryo s = new Senaryo("T-2", "yakala", "FR-17", "anonim", List.of(
            new Senaryo.Adim("GET", "/api/kod", null, 200, null, Map.of("k", "/kod"), null, ""),
            new Senaryo.Adim("GET", "/api/x/{k}", null, 200, Map.of("/gelen", "/api/x/123456",
                "@Content-Type", "~json", "/yok", "!"), null, null, "")), "cevrimdisi");
        assertThat(new SenaryoCalistirici(YetkiHaritasi.oku(PROJE)).calistir(s, taban).gecti()).isTrue();
    }

    @Test
    void basindaEgikCizgiOlmayanYakalaYoluGecersizSayilir() {
        String json = """
            [{"id":"LLM-01","baslik":"yakala","gereksinim":"FR-21","adimlar":[
              {"yontem":"GET","yol":"/api/saglik","beklenenKod":200,"yakala":{"d":"durum"}}]}]""";

        SenaryoAyristirici.Sonuc sonuc = SenaryoAyristirici.ayristir(json, "llm", null);

        assertThat(sonuc.gecerli()).isEmpty();
        assertThat(sonuc.gecersiz()).singleElement().asString().contains("yakala");
    }

    @Test
    void yakalananBoslukluDegerYolaKodlanarakKonurVeDegismez() throws Exception {
        List<Yakalanan> kayit = new CopyOnWriteArrayList<>();
        String taban = sahteSunucu(kayit, y -> new Object[]{200, "{\"ad\":\"Sırt Çantası\"}"});
        Senaryo s = new Senaryo("T-3", "bosluk", "FR-17", "anonim", List.of(
            new Senaryo.Adim("GET", "/api/kod", null, 200, null, Map.of("ad", "/ad"), null, ""),
            new Senaryo.Adim("GET", "/api/x/{ad}", null, 200, null, null, null, "")), "llm");

        SenaryoSonucu sonuc = new SenaryoCalistirici(YetkiHaritasi.oku(PROJE)).calistir(s, taban);

        assertThat(sonuc.bulgular()).isEmpty();
        assertThat(kayit).extracting(Yakalanan::yol).containsExactly("/api/kod", "/api/x/Sırt Çantası");
    }

    @Test
    void alanKarsilastirmaOperatorleri() {
        assertThat(SenaryoCalistirici.karsilastir("/a", "*", true, "x")).isNull();
        assertThat(SenaryoCalistirici.karsilastir("/a", "*", false, null)).isNotNull();
        assertThat(SenaryoCalistirici.karsilastir("/a", "!", false, null)).isNull();
        assertThat(SenaryoCalistirici.karsilastir("/a", "!", true, "1")).isNotNull();
        assertThat(SenaryoCalistirici.karsilastir("/a", "~bc", true, "abcd")).isNull();
        assertThat(SenaryoCalistirici.karsilastir("/a", "!~bc", true, "abcd")).isNotNull();
        assertThat(SenaryoCalistirici.karsilastir("/a", ">5", true, "6")).isNull();
        assertThat(SenaryoCalistirici.karsilastir("/a", "<5", true, "6")).isNotNull();
        assertThat(SenaryoCalistirici.karsilastir("/a", "65", true, "65")).isNull();
        assertThat(SenaryoCalistirici.karsilastir("/a", "65", true, "80")).contains("80");
    }

    private static Senaryo.Adim adim(String yontem, String yol, int kod) {
        return new Senaryo.Adim(yontem, yol, null, kod, null, null, null, "");
    }

    // ------------------------------------------------------------------ eksik test analizi ve rapor

    @Test
    void eksikTestAnaliziKimlikVeAnahtarKelimeyleEslestirir() {
        List<Gereksinim> g = List.of(
            new Gereksinim("FR-01", List.of("ucret"), "ücret"),
            new Gereksinim("FR-02", List.of("iade"), "iade"),
            new Gereksinim("FR-03", List.of("maskele"), "maskeleme"),
            new Gereksinim("FR-04", List.of("zz"), "kısa anahtar yok sayılır"));
        List<MevcutTest> t = List.of(
            new MevcutTest("KargoAkisTest", "reddedilenSiparisinUcretiIadeEdilir", "x"),
            new MevcutTest("GizlilikTest", "fr03Dogrulanir", "y"));
        List<EksikTestAnalizi.Kapsam> k = EksikTestAnalizi.analizEt(g, t, List.of());
        assertThat(k).extracting(EksikTestAnalizi.Kapsam::kapsaniyor).containsExactly(true, true, true, false);
        assertThat(k.get(0).eslesenTestler()).containsExactly("KargoAkisTest#reddedilenSiparisinUcretiIadeEdilir");
        assertThat(EksikTestAnalizi.katla("İŞLEM Çağrı ığ")).isEqualTo("islem cagri ig");
        assertThat(EksikTestAnalizi.oneri(k.get(3))).contains("FR-04").contains("eklenmeli");
    }

    @Test
    void raporMarkdownKapsamVeBasarisizSenaryoLoguIcerir(@TempDir Path tmp) throws Exception {
        AjanRaporu r = new AjanRaporu();
        r.zaman = "t";
        r.mod = "CEVRIMDISI";
        Senaryo s = new Senaryo("X-1", "Kalan | senaryo", "FR-01", "taha", List.of(adim("GET", "/api/ben", 200)), "cevrimdisi");
        SenaryoCalistirici.AdimSonucu a = new SenaryoCalistirici.AdimSonucu(1, "GET", "/api/ben", 200, 500, "{}",
            List.of("sunucu hatası 500"));
        r.sonuclar.add(new SenaryoSonucu(s, false, List.of(a),
            List.of(new SenaryoCalistirici.Bulgu("SUNUCU_HATASI", 1, "sunucu hatası 500")), List.of("#1 GET /api/ben -> 500")));
        r.senaryolar.add(s);
        r.olasiNedenler.put("X-1", "İşlenmeyen istisna");
        r.kapsam = EksikTestAnalizi.analizEt(List.of(new Gereksinim("FR-01", List.of("ucret"), "Ücret kuralı")), List.of(), List.of(s));
        RaporYazici.yaz(r, tmp);
        String md = Files.readString(tmp.resolve("ai-agent-report.md"));
        assertThat(r.basarili()).isFalse();
        assertThat(md).contains("BAŞARISIZ").contains("**Kalan:** 1").contains("#1 GET /api/ben -> 500")
            .contains("İşlenmeyen istisna").contains("EKSİK").contains("Eksik test önerileri")
            .contains("[SUNUCU_HATASI]");
        JsonNode js = JSON.readTree(Files.readString(tmp.resolve("ai-agent-report.json")));
        assertThat(js.get("sonuc").asText()).isEqualTo("BASARISIZ");
        assertThat(js.at("/beklenmeyenDavranislar/0/tur").asText()).isEqualTo("SUNUCU_HATASI");
        assertThat(js.at("/eksikTestOnerileri/0").asText()).contains("FR-01");
    }
}
