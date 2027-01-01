package tk.kargo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** CI/CD iş akışı dosyasının, testlerle ve "önce doğrula, sonra yayınla" kuralıyla tutarlılığı. */
class IsAkisiTest {

    private static String oku(String yol) throws IOException {
        return Files.readString(Path.of(yol), StandardCharsets.UTF_8);
    }

    @Test
    void e2eEkranGoruntuleriTestinYazdigiKlasordenYuklenir() throws IOException {
        assertThat(oku("src/test/java/tk/kargo/e2e/TemelE2E.java")).contains("\"e2e-screenshots\"");
        assertThat(oku(".github/workflows/ci-cd.yml")).contains("target/e2e-screenshots");
    }

    @Test
    void imajSaglikKontroluGecmedenYayinlanmaz() throws IOException {
        String akis = oku(".github/workflows/ci-cd.yml");
        assertThat(akis).doesNotContain("push: true");
        int kontrol = akis.indexOf("saglik_kontrolu \"$IMAGE\"");
        int yayin = akis.indexOf("docker push");
        assertThat(kontrol).isPositive();
        assertThat(yayin).isGreaterThan(kontrol);
    }
}
