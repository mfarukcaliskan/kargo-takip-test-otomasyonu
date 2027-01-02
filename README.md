# TK Mağaza ve Kargo Takip: test otomasyonu ve CI/CD

## Katkı

Kargo takip uygulaması NYP dersinde Taha Karaca ile birlikte geliştirildi. Bu depodaki YDG çalışması (birim, entegrasyon, E2E ve AI Agent testleri, CI/CD hattı, JaCoCo, deploy) bana aittir; yalnız ilk ortak sürümden gelen 9 birim test metodu Taha Karaca'nın commit'indendir.

Yazılım Doğrulama ve Geçerleme dersi projesi. Java 21 ile yazılmış bir mağaza ve kargo takip web uygulaması, dört test aşaması ve GitHub Actions üzerinde çalışan bir CI/CD hattı içerir.

Uygulamada müşteri alışveriş yapıp kargosunu izler, görevli siparişi onaylayıp kargo durumunu günceller, yönetici bakiye yükler (yalnız API ile, `POST /api/yonetici/bakiye`; web arayüzünde ekranı yoktur). Web katmanı JDK'nın kendi HTTP sunucusunu kullanır (`WebSunucu`); ana kodda dış kütüphane yoktur.

**Veritabanı yoktur.** Web uygulaması veriyi bellekte tutar ve yeniden başlayınca örnek verilere döner. Dosyaya kayıt yalnız konsol sürümündedir (`VeriDeposu`, `veri/kayit.dat`); entegrasyon testleri bu dosya katmanını ayrıca sınar.

## Pipeline

`Code Commit -> Unit Test -> Integration Test -> E2E Test -> AI Agent Test -> Deploy` ([ci-cd.yml](.github/workflows/ci-cd.yml))

Her push ve pull request hattı başlatır. Bir aşama kalırsa sonrakiler çalışmaz ve deploy edilmez. Raporlar her koşuda artifact olarak yüklenir.

Deploy yalnız `main` dalında çalışır: Docker imajı derlenir, `/api/saglik` kontrolünü geçerse ghcr.io'ya gönderilir, oradan çekilip yeniden kontrol edilir, sonra `latest` etiketi güncellenir. Sürekli açık bir canlı sunucu yoktur (`RENDER_DEPLOY_HOOK` tanımlanırsa Render tetiklenir). Ayrıntılar: [docs/ci-cd.md](docs/ci-cd.md).

## Test aşamaları

| Aşama | Komut | Ne sınanır | Test sayısı |
|---|---|---|---|
| Birim | `mvn test` | Ücret, sepet, cüzdan, kargo durum geçişleri, maskeleme, hesap (JUnit 5, Mockito, AssertJ, Excel kaynaklı parametreli testler) | 732 |
| Entegrasyon | `mvn verify -Pintegration` | Gerçek HTTP sunucusu üzerinden API ve sipariş akışı, eş zamanlılık, konsol ile servisler, dosyaya kaydetme ve geri yükleme | 70 |
| E2E | `mvn verify -Pe2e` | Selenium ve Chrome ile giriş, mağaza, girişsiz takip, görevli ekranı, yetki, uçtan uca iş akışı | 41 |
| AI Agent | `mvn verify -Pai-agent` | Ajanın senaryo koşusu ve ajanın kendi mantık testleri | 42 |

## AI Agent ne yapıyor

Kod: `src/test/java/tk/kargo/ai/`

1. [Gereksinim listesini](docs/gereksinimler.md) (26 madde) okur.
2. Senaryo hazırlar: elle yazılmış 41 kural tabanlı senaryo her koşuda çalışır. Anahtar tanımlıysa dil modeli (CI'da Groq `openai/gpt-oss-120b`) gereksinimlerden ve kısa bir API özetinden ek senaryo üretir.
3. Model cevabını şemaya göre doğrular; geçersiz senaryoyu nedeniyle raporlayıp eler.
4. Her senaryoyu yeni açılan bir sunucuda HTTP ile çalıştırır; 5xx, yığın izi ve gizli veri sızıntısı arar.
5. Dokunulmayan uç noktaları ve gereksinim kapsamını çıkarır, kalan senaryoların logunu ve olası nedenini yazar.

Rapor: `target/ai-agent-report.md` (CI'da koşu özetinde ve `ai-agent-report` artifact'inde).

### Sınırları

- Model yanlış beklenti yazabilir. Bu yüzden yalnız beklentisi (durum kodu ya da alan değeri) tutmayan model senaryosu hattı durdurmaz, **UYARI** olur. Bunun bedeli: model senaryosunun yakaladığı bir iş kuralı hatası da UYARI görünür. Model korumalı bir uçta 401/403 beklerken 2xx gelirse olası yetki açığı sayılır ve hat durur; 401 ile 403 karışıklığı ve herkese açık uçtaki 401/403 beklentisi UYARI kalır. Korumalı uç listesi WebSunucu kaynağından okunur; bir uçtan yetki kontrolü silinirse liste onu korumasız sayar. Bu durumu entegrasyon testlerindeki yetki testleri yakalar. 5xx, yığın izi, veri sızıntısı, JSON olmayan API cevabı ve yapılamayan istek her zaman durdurur; kural tabanlı senaryolarda her tutarsızlık durdurur.
- Modelin yazdığı "olası neden" doğrulanmış bir teşhis değildir; yanlış çıkabilir.
- Eksik test analizi sezgiseldir: test adlarında gereksinim kimliği ve anahtar kelime arar, uç noktada yalnız çağrının varlığına bakar. Testin doğru şeyi sınadığını ölçmez.
- Model senaryoları koşudan koşuya değişebilir.
- Model tanımlı olduğu halde 3 denemede ulaşılamazsa AI Agent aşaması **kalır** ve deploy edilmez. Anahtar hiç tanımlı değilse (ör. fork PR’ları) yalnız kural tabanlı senaryolar çalışır, rapor bunu yazar ve aşama kalmaz.

Ayrıntılar: [docs/testler/ai-agent.md](docs/testler/ai-agent.md).

## Kod kapsamı (JaCoCo)

Dört test aşamasının toplamı, 2 Ocak 2027 yerel ölçümü:

| Ölçü | Kapsam |
|---|---|
| Satır | %43,5 |
| Dal | %48,4 |
| Komut | %43,1 |

Toplamı düşüren, otomatik testi olmayan Swing masaüstü arayüzüdür. Bu sınıflar (ve `Main`) hesap dışı bırakılırsa satır kapsamı %70,4'tür. Eşik konmamıştır, yalnız raporlanır.

Rapor: yerelde `target/site/jacoco/index.html`, CI'da `jacoco-report` artifact'i. Toplam sayı için aşamaları `clean` yapmadan art arda çalıştırın.

## Nasıl çalıştırılır

Java 21 ve Maven gerekir; E2E için ayrıca Chrome.

```bash
mvn -DskipTests package
java -jar target/tk-kargo.jar      # http://127.0.0.1:8080/
```

Docker ile:

```bash
docker build -t tk-kargo . && docker run --rm -p 8080:8080 tk-kargo
```

Tüm testler ve kapsam raporu:

```bash
mvn clean test
mvn verify -Pintegration
mvn verify -Pe2e
mvn verify -Pai-agent
```

Modelli ajan koşusu için `AI_API_KEY` (Groq) ortam değişkenini verin. Yerel Ollama için `AI_BASE_URL=http://localhost:11434/v1` ve `AI_MODEL` yeterlidir.

## Konsol ve masaüstü sürümü

Aynı depo, Nesneye Yönelik Programlama Laboratuvarı için hazırlanan konsol ve Swing uygulamasını da içerir: [docs/NYP.md](docs/NYP.md). UML diyagramı: [docs/UML.md](docs/UML.md).
