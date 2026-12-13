package tk.kargo.ai;

import java.util.List;

/** docs/gereksinimler.md içindeki tek bir fonksiyonel gereksinim. */
public record Gereksinim(String id, List<String> anahtarlar, String metin) {}
