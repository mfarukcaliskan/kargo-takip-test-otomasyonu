package tk.kargo.ai;

/** Test kaynak ağacında bulunan tek bir test metodu. */
public record MevcutTest(String sinif, String metot, String dosya) {
    public String ad() {
        return sinif + "#" + metot;
    }
}
