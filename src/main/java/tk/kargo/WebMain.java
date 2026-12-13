package tk.kargo;

/** Web uygulamasını başlatır: java -cp ... tk.kargo.WebMain [port] */
public class WebMain {
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        WebSunucu sunucu = new WebSunucu(new KargoSistemi(), new HesapServisi());
        int gercek = sunucu.baslat(port);
        System.out.println("TK Kargo web uygulaması: http://127.0.0.1:" + gercek + "/");
        Runtime.getRuntime().addShutdownHook(new Thread(sunucu::durdur));
    }
}
