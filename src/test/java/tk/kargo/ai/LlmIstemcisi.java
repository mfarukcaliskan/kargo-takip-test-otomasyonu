package tk.kargo.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * OpenAI uyumlu /chat/completions istemcisi (Groq, Ollama, OpenRouter vb.). Ek bağımlılık yoktur.
 * Ayarlar ortam değişkeninden: AI_BASE_URL, AI_API_KEY, AI_MODEL, AI_REASONING_EFFORT.
 */
public class LlmIstemcisi implements SenaryoUretici {
    public static final String VARSAYILAN_URL = "https://api.groq.com/openai/v1";
    public static final String VARSAYILAN_MODEL = "openai/gpt-oss-120b";
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String SISTEM_ISTEMI = """
        Sen bir yazilim test uzmanisin. Kullanici sana bir kargo takip/magaza web uygulamasinin \
        fonksiyonel gereksinimlerini ve JSON API ozetini verecek. Gereksinimlerden HTTP test senaryolari uret.
        YALNIZCA {"senaryolar":[...]} bicimli bir JSON nesnesi dondur (aciklama veya markdown yok). Her eleman su semaya uymali:
        {"id":"LLM-01","baslik":"...","gereksinim":"FR-NN","oturum":"anonim|admin|faruk|taha",
         "adimlar":[{"yontem":"GET|POST|DELETE","yol":"/api/...","govde":{"alan":"deger"},
                     "beklenenKod":200,"beklenenAlanlar":{"/bakiye":"beklenen deger"}}]}
        Kurallar: yol goreli olmali. govde duz form alanlaridir. beklenenAlanlar anahtarlari cevabin kokunden baslayan JSON isaretcisidir \
        ve HER ZAMAN nesnedir, dizi degil (DOGRU: {"/bakiye":"2500","/hata":"*"}; YANLIS: ["/bakiye"] ve {"/json/bakiye":"2500"}; "json" diye bir alan yoktur). \
        Yalnizca API ozetindeki alan adlarini ve durum kodlarini kullan. Giris icin giris adimi yazma, "oturum" alanini kullan. deger "*" (var), "!" (yok), "~parca" (icerir) veya tam deger olabilir. Yola {degisken} yazma. Sepet ve siparis icin oturum "taha" olmali. \
        Her senaryo bagimsiz taze bir sunucuda calisir. En fazla 12 senaryo, senaryo basina en fazla 6 adim uret. \
        Sinir degerlere, yetkisiz erisime ve gecersiz girdiye odaklan.""";

    private static final String API_OZETI = """
        API: GET /api/saglik; GET /api/urunler?ara=; POST /api/giris(kullaniciAdi,parola); POST /api/cikis; GET /api/ben; \
        GET /api/takip/{TK-NNNN}?kod=; GET|POST /api/sepet(urunId,adet); DELETE /api/sepet/{urunId}; \
        POST /api/siparis(adres); GET /api/siparisler; GET /api/kargolarim; GET /api/bildirimler; GET /api/cuzdan; \
        GET /api/gorevli/siparisler; POST /api/gorevli/siparisler/{S-NNN}/kabul|red; GET /api/gorevli/kargolar; \
        POST /api/gorevli/kargolar/{TK-NNNN}/ilerlet(teslimKodu,teslimAlan)|basarisiz(neden); \
        POST /api/yonetici/bakiye(kullaniciAdi,tutar). Hata yanitlari {"hata":"..."}. \
        Durum kodlari: 200 basari; 201 yalniz sepete ekleme ve siparis; 400 gecersiz girdi (hatali parola dahil); 401 giris yok; \
        403 yetki yok; 404 bulunamadi; 405 yontem desteklenmiyor; 409 durum cakismasi. \
        Cevap alanlari: saglik {durum:"UP",uygulama}; urunler [{id,ad,aciklama,fiyat,agirlikKg}]; ben {kullaniciAdi,ad,rol,bakiye}; \
        sepet {kalemler:[{urunId,ad,adet,tutar}],urunTutari,agirlikKg,kargoUcreti,genelToplam}; \
        siparis {numara,urunTutari,kargoUcreti,genelToplam,durum,takipNumarasi,musteri}; cuzdan {bakiye,hareketler}; \
        takip {takipNumarasi,durum,gonderici,alici,aliciTelefon,aliciAdres,hareketler}. \
        Hesaplar: admin(YONETICI), faruk(GOREVLI), taha(MUSTERI, 2500 TL). Urunler: 1 Kulaklik 799 TL 0.4kg, \
        2 Sirt Cantasi 649 TL 0.8kg, 3 Termos 399 TL 0.6kg. Hazir kargolar TK-1001 (Taha, teslim kodu 1234), TK-1002.""";

    private final String tabanUrl;
    private final String anahtar;
    private final String model;
    private final HttpClient istemci;
    private final Duration zamanAsimi;
    /** Boş değilse isteğe reasoning_effort olarak eklenir. */
    private String dusunme;
    /** Son cevabın finish_reason değeri; "length" ise cevap sınıra takılıp yarım kalmıştır. */
    private String bitisNedeni = "bilinmiyor";
    private static final int CEVAP_SINIRI = 4096;

    public LlmIstemcisi(String tabanUrl, String anahtar, String model, Duration zamanAsimi) {
        this.tabanUrl = tabanUrl.endsWith("/") ? tabanUrl.substring(0, tabanUrl.length() - 1) : tabanUrl;
        this.anahtar = anahtar == null ? "" : anahtar;
        this.model = model;
        this.zamanAsimi = zamanAsimi;
        this.istemci = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    /**
     * Ortam değişkenlerinden istemci kurar. Anahtar yoksa ve AI_BASE_URL de açıkça verilmemişse null döner
     * (çevrimdışı mod). Ollama için AI_BASE_URL=http://localhost:11434/v1 yeterlidir (anahtar gerekmez).
     */
    public static LlmIstemcisi ortamdan(Map<String, String> ortam) {
        String url = bosDegilse(ortam.get("AI_BASE_URL"));
        String anahtar = bosDegilse(ortam.get("AI_API_KEY"));
        if (anahtar == null && url == null) return null;
        String model = bosDegilse(ortam.get("AI_MODEL"));
        LlmIstemcisi llm = new LlmIstemcisi(url == null ? VARSAYILAN_URL : url, anahtar,
            model == null ? VARSAYILAN_MODEL : model, Duration.ofSeconds(90));
        llm.dusunme = bosDegilse(ortam.get("AI_REASONING_EFFORT"));
        if (llm.dusunme == null && llm.model.contains("gpt-oss")) llm.dusunme = "low";
        return llm;
    }

    private static String bosDegilse(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    @Override
    public String mod() {
        return "LLM";
    }

    public String model() {
        return model;
    }

    public String tabanUrl() {
        return tabanUrl;
    }

    /** Tek bir sohbet çağrısı yapar ve ilk cevabın metnini döndürür. */
    public String sohbet(String sistem, String kullanici) throws Exception {
        return sohbet(sistem, kullanici, false);
    }

    private String sohbet(String sistem, String kullanici, boolean jsonModu) throws Exception {
        ObjectNode govde = JSON.createObjectNode();
        govde.put("model", model);
        govde.put("temperature", 0);
        govde.put("max_completion_tokens", CEVAP_SINIRI);
        if (jsonModu) govde.putObject("response_format").put("type", "json_object");
        if (dusunme != null) govde.put("reasoning_effort", dusunme);
        ArrayNode mesajlar = govde.putArray("messages");
        mesajlar.addObject().put("role", "system").put("content", sistem);
        mesajlar.addObject().put("role", "user").put("content", kullanici);
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(tabanUrl + "/chat/completions"))
            .timeout(zamanAsimi).header("Content-Type", "application/json");
        if (!anahtar.isEmpty()) b.header("Authorization", "Bearer " + anahtar);
        HttpResponse<String> y = istemci.send(
            b.POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(govde), StandardCharsets.UTF_8)).build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (y.statusCode() / 100 != 2) {
            String g = y.body() == null ? "" : y.body();
            throw new IllegalStateException("LLM HTTP " + y.statusCode() + ": " + (g.length() > 160 ? g.substring(0, 160) : g));
        }
        JsonNode secim = JSON.readTree(y.body()).at("/choices/0");
        bitisNedeni = secim.path("finish_reason").asText("bilinmiyor");
        JsonNode icerik = secim.at("/message/content");
        if (icerik.isMissingNode() || !icerik.isTextual()) {
            throw new IllegalStateException("LLM yanıtında choices[0].message.content yok (finish_reason: " + bitisNedeni + ")");
        }
        return icerik.asText();
    }

    @Override
    public Uretim uret(List<Gereksinim> gereksinimler) throws Exception {
        String liste = gereksinimler.stream().map(g -> g.id() + ": " + g.metin()).collect(Collectors.joining("\n"));
        String cevap = sohbet(SISTEM_ISTEMI, "Gereksinimler:\n" + liste + "\n\n" + API_OZETI, true);
        Set<String> bilinen = gereksinimler.stream().map(Gereksinim::id).collect(Collectors.toSet());
        SenaryoAyristirici.Sonuc sonuc = SenaryoAyristirici.ayristir(cevap, "llm", bilinen);
        List<String> notlar = new ArrayList<>();
        notlar.add("Senaryolar " + model + " modelinden (" + tabanUrl + ") alındı; her biri JSON şemasına göre "
            + "doğrulandı: " + sonuc.gecerli().size() + " geçerli, " + sonuc.gecersiz().size() + " geçersiz.");
        notlar.add("Cevabın bitiş nedeni (finish_reason: " + bitisNedeni + ").");
        return new Uretim(mod(), sonuc.gecerli(), sonuc.gecersiz(), notlar);
    }

    /** Eksik test / hata nedeni yorumu için kısa metin üretir; hata olursa istisna fırlatır. */
    public String yorumla(String gorev, String veri) throws Exception {
        return sohbet("Sen bir yazilim test analistisin. Turkce, en fazla 6 madde, kisa ve somut yanit ver.",
            gorev + "\n\n" + veri);
    }
}
