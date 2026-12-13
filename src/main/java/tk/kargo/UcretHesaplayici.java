package tk.kargo;

public class UcretHesaplayici {
    public int hesapla(double agirlikKg) {
        // Kayan nokta toplama hatasını (3.0000000000000004) gram hassasiyetine yuvarlayarak gider.
        if (Double.isFinite(agirlikKg)) agirlikKg = Math.round(agirlikKg * 1000) / 1000.0;
        if (!Double.isFinite(agirlikKg) || agirlikKg <= 0 || agirlikKg > 30) {
            throw new IllegalArgumentException("Ağırlık 0 ile 30 kg arasında olmalı.");
        }
        return 50 + (int) Math.ceil(agirlikKg) * 15;
    }
}
