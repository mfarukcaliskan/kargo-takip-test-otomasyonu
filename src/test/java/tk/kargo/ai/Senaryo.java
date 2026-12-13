package tk.kargo.ai;

import java.util.List;
import java.util.Map;

/**
 * Ajanın ürettiği test senaryosu (JSON şemasının Java karşılığı).
 *
 * @param oturum anonim | admin | faruk | taha (varsayılan oturum)
 * @param kaynak "cevrimdisi" veya "llm"
 */
public record Senaryo(String id, String baslik, String gereksinim, String oturum,
                      List<Adim> adimlar, String kaynak) {

    /**
     * Tek HTTP adımı.
     *
     * @param govde             form alanları (x-www-form-urlencoded olarak gönderilir)
     * @param beklenenAlanlar   JSON işaretçisi -> beklenti. İşaretçi "@Baslik" ise yanıt başlığıdır.
     *                          Beklenti: "*" var, "!" yok, "~x" içerir, "!~x" içermez, ">n" / "<n", aksi halde eşit.
     * @param yakala            değişken adı -> JSON işaretçisi; sonraki adımlarda {ad} olarak kullanılır
     * @param yasakliMetinler   yanıt gövdesinde bulunmaması gereken metinler (sızıntı denetimi)
     * @param oturum            boş değilse yalnızca bu adım için oturumu değiştirir
     */
    public record Adim(String yontem, String yol, Map<String, String> govde, int beklenenKod,
                       Map<String, String> beklenenAlanlar, Map<String, String> yakala,
                       List<String> yasakliMetinler, String oturum) {
        public Adim {
            govde = govde == null ? Map.of() : govde;
            beklenenAlanlar = beklenenAlanlar == null ? Map.of() : beklenenAlanlar;
            yakala = yakala == null ? Map.of() : yakala;
            yasakliMetinler = yasakliMetinler == null ? List.of() : yasakliMetinler;
        }
    }
}
