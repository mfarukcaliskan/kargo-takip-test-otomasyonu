package tk.kargo.ai;

import java.util.List;

/** Gereksinimlerden senaryo üreten bileşen. LLM ve çevrimdışı uygulamalar aynı arayüzü paylaşır. */
public interface SenaryoUretici {
    /**
     * @param mod         "LLM" veya "CEVRIMDISI"
     * @param senaryolar  doğrulanmış senaryolar
     * @param gecersiz    şemaya uymadığı için atılan çıktıların nedenleri
     * @param notlar      mod ile ilgili açıklamalar (ör. LLM'e ulaşılamadı, çevrimdışına düşüldü)
     */
    record Uretim(String mod, List<Senaryo> senaryolar, List<String> gecersiz, List<String> notlar) {}

    Uretim uret(List<Gereksinim> gereksinimler) throws Exception;

    String mod();
}
