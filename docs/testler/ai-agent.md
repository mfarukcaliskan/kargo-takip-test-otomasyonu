# AI Agent Test Aşaması

Kod: `src/test/java/tk/kargo/ai/` (paket `tk.kargo.ai`). Giriş testi `AiAgentIT`; ajan mantığının birim testleri `AjanMantikIT`. Çalıştırma: `mvn verify -Pai-agent`. Rapor: `target/ai-agent-report.md` ve `target/ai-agent-report.json`.

## Ne yapar?

| Gereksinim (ders duyurusu) | Karşılığı |
|---|---|
| Gereksinimleri analiz edip test senaryosu üretmek | `GereksinimOkuyucu` [`docs/gereksinimler.md`](../gereksinimler.md) içindeki `FR-NN` maddelerini okur; `KuralTabanliUretici` (çevrimdışı) veya `LlmIstemcisi` (LLM) senaryo üretir. |
| Mevcut testlerdeki eksikleri belirlemek | `EksikTestAnalizi`, `src/test/java` altındaki test sınıf/metot adlarını gereksinim kimliği ve anahtar kelimeleriyle eşleştirir; kapsanmayanları ve öneriyi raporlar (LLM varsa yorumlatır). |
| Senaryoları uygulama üzerinde çalıştırmak | `SenaryoCalistirici`, her senaryo için taze bir `WebSunucu(new KargoSistemi(), new HesapServisi())` başlatır (port 0) ve HTTP ile adımları uygular; oturumlar hazır hesaplarla (`admin`, `faruk`, `taha`) açılır. |
| Beklenmeyen davranışları tespit etmek | 5xx, beklenmeyen durum kodu, API'de JSON olmayan yanıt, hata gövdesinde yığın izi/iç ayrıntı, parola/oturum sızıntısı, girişsiz yanıtta maskelenmemiş telefon, senaryonun belirttiği yasaklı metinler. |
| Sonuçları analiz edip rapor üretmek | `RaporYazici`: özet, mod, senaryo sayıları, beklenmeyen davranışlar, eksik test önerileri. |
| Hata durumunda log inceleyip olası neden değerlendirmek | Başarısız senaryonun istek/yanıt logu raporlanır; olası neden LLM varsa LLM'den (ve kural tabanlı), yoksa yalnızca kural tabanlı (`TestAjani.kuralTabanliNeden`) verilir. |

`AiAgentIT`; kalan senaryo veya beklenmeyen davranış varsa **başarısız olur**, böylece pipeline durur ve deploy edilmez.

## Modlar

- **ÇEVRİMDIŞI (varsayılan):** `AI_API_KEY` ve `AI_BASE_URL` tanımlı değilse (ya da modele ulaşılamazsa, o durumda aşama ayrıca kalır) kural tabanlı senaryolar kullanılır. Bu senaryolar elle yazıldı; her biri bir gereksinim maddesine bağlıdır: sınır değerler (ör. tam 1,0 kg = 65 TL, 1,4 kg = 80 TL, tam 30 kg kabul/30 kg üstü ret), yetki matrisi (anonim/müşteri/görevli/yönetici), gizlilik/maskeleme ve sağlamlık (bozuk girdi). Her koşuda aynı senaryolar çalışır. Rapor "ÇEVRİMDIŞI ... LLM kullanılmadı" yazar.
- **LLM:** Anahtar veya `AI_BASE_URL` verilirse OpenAI uyumlu `POST {AI_BASE_URL}/chat/completions` çağrılır (Groq, Ollama, OpenRouter vb.). LLM'den gelen JSON **şemaya göre doğrulanır** (`SenaryoAyristirici`): eksik alan, bilinmeyen yöntem, mutlak/şüpheli URL, geçersiz durum kodu, bilinmeyen `FR-` kimliği, yinelenen id vb. durumda senaryo geçersiz sayılır ve raporda nedeniyle listelenir. Geçerli LLM senaryoları, deterministik çevrimdışı taban setle **birlikte** çalıştırılır.
- LLM yapılandırılmış ama senaryo isteği 3 denemede de başarısızsa aşama **kalır**. Taban senaryolar yine çalışır ve neden rapora yazılır. Denemeler arası bekleme `AI_BEKLEME_MS` (varsayılan 5000) ile uzayarak artar.
- Dil modelinden hiç geçerli senaryo gelmezse rapor başında **UYARI** satırı çıkar ve GitHub koşusunda uyarı görünür; aşama kalmaz.

| Ortam değişkeni | Varsayılan | Açıklama |
|---|---|---|
| `AI_BASE_URL` | `https://api.groq.com/openai/v1` | Ollama: `http://localhost:11434/v1` |
| `AI_API_KEY` | (yok) | Ollama için gerekmez |
| `AI_MODEL` | `openai/gpt-oss-120b` | |
| `AI_REASONING_EFFORT` | `gpt-oss` için `low`, diğerlerinde yok | Düşünen yerel modellerde (ör. `qwen3.5:4b`) `none` verin |
| `AI_LLM_SIKI` | `false` | `true` ise LLM senaryolarındaki beklenti uyuşmazlığı da hata sayılır |

Varsayılan (katı olmayan) modda, LLM kaynaklı bir senaryo yalnızca **beklenti uyuşmazlığıyla** (yanlış durum kodu/alan) kalırsa `UYARI` sayılır; çünkü model beklentiyi yanlış tahmin etmiş olabilir. İstisna: model **korumalı bir uçta 401/403 beklerken 2xx** gelirse olası yetki açığıdır (`YETKI_ACIGI`) ve pipeline durur; 401 yerine 403 (ya da tersi) gelmesi ve herkese açık uçtaki 401/403 beklentisi UYARI kalır. Korumalı uç listesi `WebSunucu` kaynağından okunur (`YetkiHaritasi`). 5xx (model beklese bile), sızıntı, yığın izi, JSON olmayan API cevabı ve yapılamayan istek her zaman hatadır ve pipeline'ı durdurur. Çevrimdışı taban senaryolar her zaman katıdır.

Senaryo isteği JSON modunda (`response_format`) ve 4096 cevap sınırıyla gider; cevabın `finish_reason` değeri rapora yazılır.

## Senaryo JSON şeması

```json
{
  "id": "UCRET-02",
  "baslik": "Tam 1,0 kg sınırı hâlâ 65 TL",
  "gereksinim": "FR-01",
  "oturum": "taha",
  "adimlar": [
    { "yontem": "POST", "yol": "/api/sepet", "govde": {"urunId": "1", "adet": "1"}, "beklenenKod": 201 },
    { "yontem": "GET", "yol": "/api/sepet", "beklenenKod": 200,
      "beklenenAlanlar": {"/agirlikKg": "1.0", "/kargoUcreti": "65"} }
  ]
}
```

- `oturum`: `anonim | admin | faruk | taha`; adımda `oturum` verilirse yalnızca o adım için geçerlidir.
- `govde`: form alanları (`application/x-www-form-urlencoded`, UTF-8).
- `beklenenAlanlar`: JSON işaretçisi (`/alan/0/ad`) veya `@Başlık` -> beklenti: `*` var, `!` yok, `~x` içerir, `!~x` içermez, `>n`/`<n`, aksi halde eşit.
- İsteğe bağlı: `yakala` (`{"kod":"/0/takipKodu"}` -> sonraki adımda `{kod}`), `yasakliMetinler` (yanıtta bulunmamalı).

## Eksik test analizi

Bir gereksinim, test sınıf/metot adında kimliği (`FR-05`/`fr05`) ya da `anahtar:` kelimelerinden biri (en az 3 harf, Türkçe karakter ve harf boyutu gözetilmez) geçiyorsa "kapsanıyor" sayılır. Yöntem sezgiseldir: yanlış pozitif (alakasız eşleşme) ve yanlış negatif üretebilir; amaç inceleme listesi çıkarmaktır, bu yüzden eksik test pipeline'ı **durdurmaz**, yalnızca raporlanır. `FR-24..26` (konsol/dosya) HTTP ile doğrulanamaz; ajan bunlar için senaryo üretmez.

## Rapor örneği (çevrimdışı)

```
# AI Agent Test Raporu
- Sonuç: BAŞARILI
- Kullanılan mod: ÇEVRİMDIŞI (kural tabanlı, LLM kullanılmadı)
- Üretilen senaryo: 41 | Geçen: 41 | Kalan: 0 | Uyarı: 0
- Beklenmeyen davranış: 0
...
## Mevcut testlerdeki eksikler: Kapsanan gereksinim 26 / 26
## Eksik test: dokunulmayan uç noktalar: 21 / 21 uca dokunuluyor
```

## Eksik test analizi

İki ayrı bakış vardır; ikisi de pipeline'ı durdurmaz.

1. **Uç nokta:** `WebSunucu` içindeki `rota(...)` satırları, `integration/` testlerinin yaptığı çağrılarla karşılaştırılır. Hiç çağrılmayan uç "Eksik test" olarak listelenir. Yalnız çağrıya bakar, cevabın doğrulanmasına bakmaz; Selenium istekleri sayılmaz.
2. **Gereksinim:** test adlarında FR kimliği ya da anahtar kelime aranır. Gevşek bir eşleştirmedir.

Dil modelinin yazdığı neden ve eksik test yorumları raporda **doğrulanmadı** diye etiketlenir. Modelin yazdığı "cevapta bulunmamalı" metni de beklenti sayılır (UYARI); ajanın kendi sızıntı kontrolleri hata olmaya devam eder.

## Genişletme

- Yeni gereksinim: `docs/gereksinimler.md` dosyasına `- **FR-NN** (anahtar: ...): metin` satırı ekleyin; senaryosu için `KuralTabanliUretici.tumSenaryolar()` içine kayıt ekleyin.
- Ajan paketindeki sınıflar (`*IT`/yardımcı) `src/test/java/tk/kargo/ai/` dışında bir şeye bağımlı değildir; yalnızca `WebSunucu`, `KargoSistemi`, `HesapServisi` ve Jackson (test bağımlılığı) kullanılır.
