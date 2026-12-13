package tk.kargo;

/**
 * Web uygulamasını başlatır: java -cp ... tk.kargo.WebMain [port]
 * Ortam değişkenleri: HOST (varsayılan 127.0.0.1; Docker'da 0.0.0.0), PORT (argüman verilmezse; varsayılan 8080).
 */
public class WebMain {
    public static void main(String[] args) throws Exception {
        String portMetni = args.length > 0 ? args[0] : System.getenv("PORT");
        int port = portMetni == null || portMetni.isBlank() ? 8080 : Integer.parseInt(portMetni.trim());
        String host = System.getenv("HOST");
        if (host == null || host.isBlank()) host = "127.0.0.1";
        WebSunucu sunucu = new WebSunucu(new KargoSistemi(), new HesapServisi());
        int gercek = sunucu.baslat(host.trim(), port);
        System.out.println("TK Kargo web uygulaması: http://" + host.trim() + ":" + gercek + "/");
        Runtime.getRuntime().addShutdownHook(new Thread(sunucu::durdur));
    }
}
