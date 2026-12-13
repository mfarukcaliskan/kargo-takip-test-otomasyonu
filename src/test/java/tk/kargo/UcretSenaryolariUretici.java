package tk.kargo;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Tek seferlik arac: src/test/resources/test-data/ucret-senaryolari.xlsx dosyasini uretir.
 * Adi *Test ile bitmedigi icin surefire tarafindan calistirilmaz.
 * Calistirma: java -cp (test-classes + POI bagimliliklari) tk.kargo.UcretSenaryolariUretici [cikis.xlsx]
 */
public final class UcretSenaryolariUretici {
    private UcretSenaryolariUretici() {}

    public static void main(String[] args) throws Exception {
        Path cikis = Path.of(args.length > 0 ? args[0] : "src/test/resources/test-data/ucret-senaryolari.xlsx");
        Files.createDirectories(cikis.toAbsolutePath().getParent());
        Object[][] satirlar = {
            {0.0001, "65", "en kucuk pozitif agirlik"},
            {0.5, "65", "yarim kilo"},
            {1.0, "65", "1 kg tam sinir"},
            {1.0001, "80", "1 kg ustu ilk dilim"},
            {1.5, "80", "yukari yuvarlama"},
            {2.0, "80", "2 kg tam sinir"},
            {2.0001, "95", "2 kg ustu"},
            {5.0, "125", "orta deger"},
            {10.0, "200", "orta deger"},
            {15.0, "275", "orta deger"},
            {29.9999, "500", "ust sinira yakin"},
            {30.0, "500", "30 kg tam ust sinir"},
            {0.0, "HATA", "sifir gecersiz"},
            {-1.0, "HATA", "negatif gecersiz"},
            {30.0001, "HATA", "ust sinir asildi"},
            {31.0, "HATA", "ust sinir asildi"},
        };
        try (XSSFWorkbook kitap = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(cikis)) {
            Sheet sayfa = kitap.createSheet("ucret");
            Row baslik = sayfa.createRow(0);
            baslik.createCell(0).setCellValue("agirlik");
            baslik.createCell(1).setCellValue("beklenenUcret");
            baslik.createCell(2).setCellValue("aciklama");
            for (int i = 0; i < satirlar.length; i++) {
                Row satir = sayfa.createRow(i + 1);
                satir.createCell(0).setCellValue((Double) satirlar[i][0]);
                satir.createCell(1).setCellValue((String) satirlar[i][1]);
                satir.createCell(2).setCellValue((String) satirlar[i][2]);
            }
            kitap.write(out);
        }
        System.out.println("Yazildi: " + cikis.toAbsolutePath());
    }
}
