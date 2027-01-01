# CI/CD Hattı

Hat tanımı: [`.github/workflows/ci-cd.yml`](../.github/workflows/ci-cd.yml)

```mermaid
flowchart LR
    A[Code Commit<br/>push / pull request] --> B[1 Unit Test<br/>mvn test]
    B --> C[2 Integration Test<br/>mvn verify -Pintegration]
    C --> D[3 E2E Test<br/>mvn verify -Pe2e]
    D --> E[4 AI Agent Test<br/>mvn verify -Pai-agent]
    E --> F{main'e push?}
    F -- evet --> G[5 Deploy<br/>paket, Docker, ghcr.io,<br/>dağıtım doğrulaması]
    F -- hayır, PR/diğer dal --> H[Bitti, deploy yok]
    B -. başarısız .-> X[Hat durur, deploy edilmez,<br/>hata raporlanır]
    C -. başarısız .-> X
    D -. başarısız .-> X
    E -. başarısız .-> X
    G -. doğrulama başarısız .-> X
```

## Aşamalar

| # | Job | Komut | Ne zaman | Artifact (her zaman yüklenir) |
|---|---|---|---|---|
| 1 | `unit-test` | `mvn -B test` | her push ve PR | `unit-test-reports` (surefire) |
| 2 | `integration-test` | `mvn -B verify -Pintegration` | 1 başarılıysa | `integration-test-reports` (failsafe) |
| 3 | `e2e-test` | `mvn -B verify -Pe2e` (Chrome, Selenium) | 2 başarılıysa | `e2e-test-reports` (failsafe, ekran görüntüleri) |
| 4 | `ai-agent-test` | `mvn -B verify -Pai-agent` | 3 başarılıysa | `ai-agent-report` (`ai-agent-report.md/.json`) |
| 5 | `deploy` | `mvn -B -DskipTests package`, Docker build, sağlık kontrolü, push, registry'den çekip yeniden kontrol | 4 başarılıysa **ve** yalnızca `main`'e push | - |

Java 21 (Temurin) ve Maven önbelleği (`setup-java` `cache: maven`) her job'da kullanılır. E2E için `ubuntu-latest` imajındaki Google Chrome kullanılır; ayrı kurulum gerekmez.

## Kod kapsamı (JaCoCo)

Her test job'ı `target/jacoco.exec` dosyasını sonrakine `jacoco-exec-N` artifact'i ile aktarır. 4. job dört aşamanın toplam raporunu `jacoco-report` artifact'i olarak yükler ve satır, dal, komut yüzdelerini koşu özetine yazar. Eşik yoktur.

## Başarısızlıkta durma kuralı

Her job bir öncekine `needs:` ile bağlıdır. Bir aşama başarısız olursa GitHub Actions sonraki job'ları **çalıştırmaz** (atlanır) ve `deploy` hiçbir koşulda başlamaz. Hata şu şekilde raporlanır:

- Başarısız adımın logu ve işaretlenen job (kırmızı) Actions ekranında görünür.
- Surefire/failsafe raporları `if: always()` ile her durumda artifact olarak yüklenir.
- AI Agent aşaması raporunu (`target/ai-agent-report.md`) ayrıca iş özetine (`GITHUB_STEP_SUMMARY`) yazar; kalan senaryolar, beklenmeyen davranışlar, log ve olası nedenler orada okunur.

Pull request'te yalnızca 1-4 koşar; `deploy` job'ı `if: github.event_name == 'push' && github.ref == 'refs/heads/main'` koşuluyla atlanır.

## Deploy aşaması

1. `mvn -B -DskipTests package` ile `target/tk-kargo.jar` üretilir (derleme doğrulaması).
2. `Dockerfile` (çok aşamalı: `maven:3-eclipse-temurin-21` ile derleme, `eclipse-temurin:21-jre` ile çalışma) ile imaj derlenir.
3. **Yayından önce doğrulama:** imaj çalıştırılır, `GET /api/saglik` yanıtı `{"durum":"UP"}` olana kadar (en çok ~60 sn) beklenir. Gelmezse konteyner logu yazılır, job başarısız olur ve registry'ye hiçbir şey gönderilmez.
4. İmaj `ghcr.io/<sahip>/<repo>:<commit-sha>` olarak gönderilir, registry'den çekilip aynı kontrol tekrarlanır; geçerse `:latest` güncellenir (`GITHUB_TOKEN`, `permissions: packages: write`).
5. `RENDER_DEPLOY_HOOK` secret'ı tanımlıysa Render deploy hook'u `curl` ile tetiklenir (opsiyonel).

Konteyner `HOST=0.0.0.0` ve `PORT=8080` ile çalışır (`WebMain` varsayılanı yerelde `127.0.0.1:8080`). `HEALTHCHECK` aynı sağlık ucunu kullanır.

## Gerekli secret ve değişkenler

| Ad | Tür | Zorunlu | Açıklama |
|---|---|---|---|
| `GITHUB_TOKEN` | otomatik | evet | ghcr.io'ya gönderim; ek ayar gerekmez. Repo ayarlarında Actions için "Read and write permissions" kapalı olsa bile job düzeyindeki `packages: write` yeterlidir. |
| `AI_API_KEY` | secret | hayır | LLM API anahtarı (ör. Groq). Yoksa ajan çevrimdışı çalışır. |
| `AI_BASE_URL` | variable | hayır | OpenAI uyumlu taban adres. Varsayılan `https://api.groq.com/openai/v1`. |
| `AI_MODEL` | variable | hayır | Model adı. Varsayılan `openai/gpt-oss-120b`. |
| `AI_LLM_SIKI` | env | hayır | `true` ise LLM kaynaklı senaryoların beklenti uyuşmazlığı da hatadır (bkz. [ai-agent.md](testler/ai-agent.md)). |
| `RENDER_DEPLOY_HOOK` | secret | hayır | Render deploy hook URL'si. |

Fork'tan gelen PR'larda secret'lar boş gelir; AI Agent aşaması çevrimdışı modda çalışır.

## Yerelde çalıştırma

```bash
mvn test                      # 1 birim testleri
mvn verify -Pintegration      # 2 entegrasyon testleri
mvn verify -Pe2e              # 3 E2E (Chrome gerekir)
mvn verify -Pai-agent         # 4 AI Agent (çevrimdışı), rapor: target/ai-agent-report.md

# LLM ile (Groq)
AI_API_KEY=... mvn verify -Pai-agent
# Yerel Ollama ile (anahtar gerekmez)
AI_BASE_URL=http://localhost:11434/v1 AI_MODEL=llama3.1 mvn verify -Pai-agent

# Paket ve Docker
mvn -DskipTests package
docker build -t tk-kargo .
docker run --rm -p 8080:8080 tk-kargo
curl http://localhost:8080/api/saglik
```

Profiller `pom.xml` içinde tanımlıdır: `-Pintegration`, `-Pe2e`, `-Pai-agent` yalnızca ilgili `*IT` sınıflarını (`**/integration/*IT.java`, `**/e2e/*IT.java`, `**/ai/*IT.java`) çalıştırır ve birim testlerini atlar.
