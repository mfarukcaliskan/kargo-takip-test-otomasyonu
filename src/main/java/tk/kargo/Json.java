package tk.kargo;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** Bağımlılıksız küçük JSON yazıcı ve form ayrıştırıcı (web katmanı için). */
final class Json {
    private Json() {}

    static String yaz(Object deger) {
        StringBuilder sb = new StringBuilder();
        yaz(sb, deger);
        return sb.toString();
    }

    private static void yaz(StringBuilder sb, Object d) {
        if (d == null) {
            sb.append("null");
        } else if (d instanceof String s) {
            metin(sb, s);
        } else if (d instanceof Number || d instanceof Boolean) {
            sb.append(d);
        } else if (d instanceof Enum<?> e) {
            metin(sb, e.name());
        } else if (d instanceof Map<?, ?> m) {
            sb.append('{');
            boolean ilk = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!ilk) sb.append(',');
                ilk = false;
                metin(sb, String.valueOf(e.getKey()));
                sb.append(':');
                yaz(sb, e.getValue());
            }
            sb.append('}');
        } else if (d instanceof Collection<?> c) {
            sb.append('[');
            boolean ilk = true;
            for (Object o : c) {
                if (!ilk) sb.append(',');
                ilk = false;
                yaz(sb, o);
            }
            sb.append(']');
        } else {
            metin(sb, d.toString());
        }
    }

    private static void metin(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        sb.append('"');
    }

    /** a=b&amp;c=d biçimli (x-www-form-urlencoded veya sorgu) metni ayrıştırır. */
    static Map<String, String> form(String ham) {
        Map<String, String> sonuc = new LinkedHashMap<>();
        if (ham == null || ham.isBlank()) return sonuc;
        for (String parca : ham.split("&")) {
            if (parca.isEmpty()) continue;
            int i = parca.indexOf('=');
            String ad = i < 0 ? parca : parca.substring(0, i);
            String deger = i < 0 ? "" : parca.substring(i + 1);
            try {
                sonuc.put(URLDecoder.decode(ad, StandardCharsets.UTF_8),
                    URLDecoder.decode(deger, StandardCharsets.UTF_8));
            } catch (IllegalArgumentException e) {
                // Kütüphanenin iç mesajı (sınıf adı vb.) istemciye gitmesin.
                throw new IllegalArgumentException("İstek verisi hatalı kodlanmış.");
            }
        }
        return sonuc;
    }
}
