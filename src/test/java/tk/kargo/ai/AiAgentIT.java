package tk.kargo.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import tk.kargo.HesapServisi;
import tk.kargo.KargoSistemi;
import tk.kargo.WebSunucu;

/**
 * AI Agent test aşaması giriş noktası (mvn verify -Pai-agent). Ajanı çalıştırır; kalan senaryo veya
 * beklenmeyen davranış varsa başarısız olur ve pipeline durur. Rapor: target/ai-agent-report.md/.json
 */
class AiAgentIT {

    @Test
    void ajanSenaryolariCalistirirVeBeklenmeyenDavranisYoksa() throws Exception {
        Path proje = Path.of(System.getProperty("basedir", ".")).toAbsolutePath().normalize();
        Path hedef = proje.resolve("target");
        AjanRaporu rapor = new TestAjani(proje, hedef, System.getenv(),
            () -> new WebSunucu(new KargoSistemi(), new HesapServisi())).calistir();

        assertThat(hedef.resolve("ai-agent-report.md")).exists();
        assertThat(hedef.resolve("ai-agent-report.json")).exists();
        assertThat(rapor.senaryolar).as("üretilen senaryo").isNotEmpty();
        System.out.println("AI Agent modu: " + rapor.mod + ", senaryo: " + rapor.senaryolar.size()
            + ", geçen: " + rapor.gecen() + ", kalan: " + rapor.kalanlar().size()
            + ", uyarı: " + rapor.uyarilar().size()
            + ", beklenmeyen davranış: " + rapor.beklenmeyenDavranislar().size()
            + ", kapsanmayan gereksinim: " + rapor.kapsanmayanlar().size());

        // GitHub Actions "::warning::" ile başlayan satırı koşu özetinde uyarı olarak gösterir.
        if (!rapor.llmUyarisi().isEmpty()) System.out.println("::warning::" + rapor.llmUyarisi());

        assertThat(rapor.llmUlasilamadi)
            .as("Dil modeline ulaşılamadı (ayrıntı: target/ai-agent-report.md)").isFalse();
        assertThat(rapor.kalanlar().stream().map(s -> s.senaryo().id()).toList())
            .as("Başarısız senaryolar (ayrıntı: target/ai-agent-report.md)").isEmpty();
        assertThat(rapor.beklenmeyenDavranislar().stream()
            .map(e -> e.getKey() + ": " + e.getValue().tur() + " " + e.getValue().ayrinti()).toList())
            .as("Beklenmeyen davranışlar").isEmpty();
        assertThat(rapor.basarili()).isTrue();
    }
}
