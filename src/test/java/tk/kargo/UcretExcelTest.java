package tk.kargo;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Veri odakli test: senaryolar test-data/ucret-senaryolari.xlsx dosyasindan (Apache POI) okunur. */
@DisplayName("UcretHesaplayici - Excel kaynakli parametrik testler")
class UcretExcelTest {
    static final String KAYNAK = "/test-data/ucret-senaryolari.xlsx";

    @ParameterizedTest(name = "[{index}] {0} kg -> {1} ({2})")
    @MethodSource("excelSenaryolari")
    void excelSatirindakiBeklentiyleUyusur(double agirlik, String beklenen, String aciklama) {
        UcretHesaplayici hesaplayici = new UcretHesaplayici();
        if ("HATA".equals(beklenen)) {
            assertThrows(IllegalArgumentException.class, () -> hesaplayici.hesapla(agirlik), aciklama);
        } else {
            assertEquals(Integer.parseInt(beklenen), hesaplayici.hesapla(agirlik), aciklama);
        }
    }

    @Test
    void excelDosyasiBeklenenSayidaSenaryoIcerir() {
        List<Arguments> satirlar = oku(KAYNAK);
        assertEquals(16, satirlar.size());
        long hataSatiri = satirlar.stream().filter(a -> "HATA".equals(a.get()[1])).count();
        assertEquals(4, hataSatiri);
    }

    @Test
    void kaynakDosyaYoksaAcikIllegalStateExceptionFirlatir() {
        IllegalStateException hata = assertThrows(IllegalStateException.class,
            () -> oku("/test-data/yok-olan-dosya.xlsx"));
        assertTrue(hata.getMessage().contains("/test-data/yok-olan-dosya.xlsx"), hata.getMessage());
        assertTrue(hata.getMessage().contains("bulunamadı"), hata.getMessage());
    }

    static Stream<Arguments> excelSenaryolari() {
        return oku(KAYNAK).stream();
    }

    /** Ilk sayfadaki (baslik satiri haric) agirlik, beklenenUcret, aciklama satirlarini okur. */
    static List<Arguments> oku(String kaynak) {
        InputStream akis = UcretExcelTest.class.getResourceAsStream(kaynak);
        if (akis == null) {
            throw new IllegalStateException("Test veri dosyası bulunamadı: " + kaynak);
        }
        try (InputStream giris = akis; Workbook kitap = new XSSFWorkbook(giris)) {
            Sheet sayfa = kitap.getSheetAt(0);
            DataFormatter bicimleyici = new DataFormatter();
            List<Arguments> sonuc = new ArrayList<>();
            for (int i = 1; i <= sayfa.getLastRowNum(); i++) {
                Row satir = sayfa.getRow(i);
                if (satir == null) continue;
                Cell agirlikHucresi = satir.getCell(0);
                if (agirlikHucresi == null || agirlikHucresi.getCellType() != CellType.NUMERIC) {
                    throw new IllegalStateException("Satır " + (i + 1) + ": ağırlık sayısal olmalı.");
                }
                sonuc.add(Arguments.of(agirlikHucresi.getNumericCellValue(),
                    bicimleyici.formatCellValue(satir.getCell(1)).trim(),
                    bicimleyici.formatCellValue(satir.getCell(2)).trim()));
            }
            return sonuc;
        } catch (IOException hata) {
            throw new IllegalStateException("Test veri dosyası okunamadı: " + kaynak, hata);
        }
    }
}
