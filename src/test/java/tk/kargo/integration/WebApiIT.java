package tk.kargo.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tk.kargo.integration.Ortam.Istemci;
import tk.kargo.integration.Ortam.Yanit;

/** HTTP katmanı: durum kodları, Allow başlığı, oturum, rol kontrolü, maskeleme, JSON biçimi. */
class WebApiIT {
    private Ortam ortam;

    @BeforeEach
    void kur() throws Exception {
        ortam = new Ortam();
    }

    @AfterEach
    void durdur() {
        ortam.close();
    }

    // ---------------------------------------------------------------- sağlık / statik

    @Test
    void saglikUcuJsonDoner() throws Exception {
        Yanit y = ortam.istemci().get("/api/saglik");
        assertThat(y.kod).isEqualTo(200);
        assertThat(y.baslik("Content-Type")).isEqualTo("application/json; charset=utf-8");
        assertThat(y.json().get("durum").asText()).isEqualTo("UP");
        assertThat(y.json().get("uygulama").asText()).isEqualTo("tk-kargo");
    }

    @Test
    void anaSayfaVeStatikDosyalarServisEdilir() throws Exception {
        Istemci i = ortam.istemci();
        Yanit ana = i.get("/");
        assertThat(ana.kod).isEqualTo(200);
        assertThat(ana.baslik("Content-Type")).startsWith("text/html");
        assertThat(i.get("/stil.css").baslik("Content-Type")).startsWith("text/css");
        assertThat(i.get("/uygulama.js").baslik("Content-Type")).startsWith("application/javascript");
        assertThat(i.get("/olmayan.txt").kod).isEqualTo(404);
    }

    @Test
    void statikAdreseGetDisindaYontemAllowGetIleReddedilir() throws Exception {
        Yanit y = ortam.istemci().post("/");
        assertThat(y.kod).isEqualTo(405);
        assertThat(y.baslik("Allow")).isEqualTo("GET");
    }

    // ---------------------------------------------------------------- ürünler

    @Test
    void urunListesiVeAlanTipleri() throws Exception {
        JsonNode liste = ortam.istemci().get("/api/urunler").json();
        assertThat(liste.isArray()).isTrue();
        assertThat(liste).hasSize(3);
        for (JsonNode u : liste) {
            assertThat(u.get("id").isInt()).isTrue();
            assertThat(u.get("ad").isTextual()).isTrue();
            assertThat(u.get("aciklama").isTextual()).isTrue();
            assertThat(u.get("fiyat").isInt()).isTrue();
            assertThat(u.get("agirlikKg").isNumber()).isTrue();
        }
        assertThat(liste.get(0).get("ad").asText()).isEqualTo("Kulaklık");
        assertThat(liste.get(0).get("fiyat").asInt()).isEqualTo(799);
    }

    @Test
    void urunAramaBuyukKucukHarfVeTurkceKarakterleBulur() throws Exception {
        Istemci i = ortam.istemci();
        assertThat(i.get("/api/urunler?ara=kulak").json()).hasSize(1);
        assertThat(i.get("/api/urunler?ara=TERMOS").json().get(0).get("ad").asText()).isEqualTo("Termos");
        assertThat(i.get("/api/urunler?ara=s%C4%B1rt").json().get(0).get("ad").asText()).isEqualTo("Sırt Çantası");
        assertThat(i.get("/api/urunler?ara=yokboyleurun").json()).isEmpty();
        assertThat(i.get("/api/urunler?ara=").json()).hasSize(3);
    }

    // ---------------------------------------------------------------- giriş / oturum

    @Test
    void basariliGirisCerezVeHesapOzetiDoner() throws Exception {
        Yanit y = ortam.istemci().post("/api/giris", "kullaniciAdi", "taha", "parola", "fenerbahçe1907");
        assertThat(y.kod).isEqualTo(200);
        assertThat(y.baslik("Set-Cookie")).startsWith("TKOTURUM=").contains("HttpOnly").contains("Path=/");
        JsonNode j = y.json();
        assertThat(j.get("kullaniciAdi").asText()).isEqualTo("taha");
        assertThat(j.get("rol").asText()).isEqualTo("MUSTERI");
        assertThat(j.get("bakiye").asInt()).isEqualTo(2500);
        assertThat(y.govde).doesNotContain("fenerbahçe1907").doesNotContain("parola");
    }

    @Test
    void kullaniciAdiBuyukKucukHarfeDuyarsizdir() throws Exception {
        assertThat(ortam.istemci().post("/api/giris", "kullaniciAdi", " TAHA ", "parola", "fenerbahçe1907").kod)
            .isEqualTo(200);
    }

    @Test
    void hataliGirisler400DonerVeOturumAcmaz() throws Exception {
        Istemci i = ortam.istemci();
        Yanit yanlisParola = i.post("/api/giris", "kullaniciAdi", "taha", "parola", "yanlis");
        assertThat(yanlisParola.kod).isEqualTo(400);
        assertThat(yanlisParola.json().get("hata").asText()).contains("hatalı");
        assertThat(yanlisParola.baslik("Set-Cookie")).isNull();
        assertThat(i.post("/api/giris", "kullaniciAdi", "yokkimse", "parola", "x").kod).isEqualTo(400);
        assertThat(i.post("/api/giris", "kullaniciAdi", "taha").kod).isEqualTo(400);
        assertThat(i.post("/api/giris").kod).isEqualTo(400);
        assertThat(i.get("/api/ben").kod).isEqualTo(401);
    }

    @Test
    void jsonGovdeFormAlanlariOlarakOkunmazBu400Doner() throws Exception {
        Yanit y = ortam.istemci().jsonGovdeyle("/api/giris",
            "{\"kullaniciAdi\":\"taha\",\"parola\":\"fenerbahçe1907\"}");
        assertThat(y.kod).isEqualTo(400);
    }

    @Test
    void cerezsizVeSahteCerezliIsteklerde401() throws Exception {
        Istemci i = ortam.istemci();
        for (String yol : new String[] {"/api/ben", "/api/sepet", "/api/siparisler", "/api/kargolarim",
                "/api/bildirimler", "/api/cuzdan", "/api/gorevli/siparisler", "/api/gorevli/kargolar"}) {
            Yanit y = i.get(yol);
            assertThat(y.kod).as(yol).isEqualTo(401);
            assertThat(y.json().get("hata").asText()).isNotBlank();
        }
        assertThat(i.post("/api/siparis", "adres", Ortam.ADRES).kod).isEqualTo(401);
        assertThat(i.post("/api/sepet", "urunId", "1").kod).isEqualTo(401);
        assertThat(i.delete("/api/sepet/1").kod).isEqualTo(401);
        assertThat(i.post("/api/yonetici/bakiye", "kullaniciAdi", "taha", "tutar", "10").kod).isEqualTo(401);
        assertThat(i.cerezle("/api/ben", "TKOTURUM=sahte123").kod).isEqualTo(401);
    }

    @Test
    void benUcuGirisSonrasiHesabiDoner() throws Exception {
        JsonNode j = ortam.taha().get("/api/ben").json();
        assertThat(j.get("ad").asText()).isEqualTo("Taha Göktuğ Karaca");
        assertThat(j.fieldNames()).toIterable().containsExactly("kullaniciAdi", "ad", "rol", "bakiye");
    }

    @Test
    void cikisOturumuSonlandirirVeTekrarlananCikisZararsizdir() throws Exception {
        Istemci i = ortam.taha();
        assertThat(i.get("/api/ben").kod).isEqualTo(200);
        Yanit c1 = i.post("/api/cikis");
        assertThat(c1.kod).isEqualTo(200);
        assertThat(c1.baslik("Set-Cookie")).contains("Max-Age=0");
        assertThat(i.get("/api/ben").kod).isEqualTo(401);
        assertThat(i.post("/api/cikis").kod).isEqualTo(200);
        assertThat(ortam.istemci().post("/api/cikis").kod).isEqualTo(200);
    }

    @Test
    void ayniHesaplaIkiOturumBirbirindenBagimsizKapanir() throws Exception {
        Istemci a = ortam.taha();
        Istemci b = ortam.taha();
        a.post("/api/cikis");
        assertThat(a.get("/api/ben").kod).isEqualTo(401);
        assertThat(b.get("/api/ben").kod).isEqualTo(200);
    }

    // ---------------------------------------------------------------- rol kontrolü (403)

    @Test
    void musteriGorevliVeYoneticiUclariniKullanamaz() throws Exception {
        Istemci taha = ortam.taha();
        assertThat(taha.get("/api/gorevli/siparisler").kod).isEqualTo(403);
        assertThat(taha.get("/api/gorevli/kargolar").kod).isEqualTo(403);
        assertThat(taha.post("/api/gorevli/siparisler/S-1/kabul").kod).isEqualTo(403);
        assertThat(taha.post("/api/gorevli/siparisler/S-1/red").kod).isEqualTo(403);
        assertThat(taha.post("/api/gorevli/kargolar/TK-1001/ilerlet").kod).isEqualTo(403);
        assertThat(taha.post("/api/gorevli/kargolar/TK-1001/basarisiz", "neden", "kimse yoktu").kod).isEqualTo(403);
        assertThat(taha.post("/api/yonetici/bakiye", "kullaniciAdi", "taha", "tutar", "100").kod).isEqualTo(403);
    }

    @Test
    void gorevliVeYoneticiMusteriUclariniKullanamaz() throws Exception {
        for (Istemci i : new Istemci[] {ortam.gorevli(), ortam.admin()}) {
            assertThat(i.get("/api/sepet").kod).isEqualTo(403);
            assertThat(i.post("/api/sepet", "urunId", "1").kod).isEqualTo(403);
            assertThat(i.delete("/api/sepet/1").kod).isEqualTo(403);
            assertThat(i.post("/api/siparis", "adres", Ortam.ADRES).kod).isEqualTo(403);
            assertThat(i.get("/api/siparisler").kod).isEqualTo(403);
            assertThat(i.get("/api/kargolarim").kod).isEqualTo(403);
            assertThat(i.get("/api/cuzdan").kod).isEqualTo(403);
            assertThat(i.get("/api/bildirimler").kod).isEqualTo(403);
        }
    }

    @Test
    void gorevliYoneticiUcunuKullanamazAmaYoneticiGorevliUclarinaGirebilir() throws Exception {
        assertThat(ortam.gorevli().post("/api/yonetici/bakiye", "kullaniciAdi", "taha", "tutar", "5").kod)
            .isEqualTo(403);
        assertThat(ortam.admin().get("/api/gorevli/kargolar").kod).isEqualTo(200);
    }

    @Test
    void yoneticiBakiyeYuklemesiCuzdanaYansir() throws Exception {
        Istemci admin = ortam.admin();
        Istemci taha = ortam.taha();
        assertThat(admin.post("/api/yonetici/bakiye", "kullaniciAdi", "taha", "tutar", "500").kod).isEqualTo(200);
        assertThat(taha.get("/api/cuzdan").json().get("bakiye").asInt()).isEqualTo(3000);
        assertThat(taha.get("/api/ben").json().get("bakiye").asInt()).isEqualTo(3000);
    }

    // ---------------------------------------------------------------- 404 / 405

    @Test
    void bilinmeyenYollar404Doner() throws Exception {
        Istemci i = ortam.taha();
        assertThat(i.get("/api/yok").kod).isEqualTo(404);
        assertThat(i.post("/api/yok").kod).isEqualTo(404);
        assertThat(i.get("/api/takip/").kod).isEqualTo(404);
        assertThat(i.delete("/api/sepet/abc").kod).isEqualTo(404);
        assertThat(i.get("/api/gorevli/siparisler/S-1/kabul/fazla").kod).isEqualTo(404);
        Yanit y = i.get("/api/yok");
        assertThat(y.json().get("hata").asText()).contains("/api/yok");
    }

    @Test
    void yanlisYontem405VeAllowBasligiDoner() throws Exception {
        Istemci i = ortam.istemci();
        Yanit saglik = i.post("/api/saglik");
        assertThat(saglik.kod).isEqualTo(405);
        assertThat(saglik.baslik("Allow")).isEqualTo("GET");

        Yanit giris = i.get("/api/giris");
        assertThat(giris.kod).isEqualTo(405);
        assertThat(giris.baslik("Allow")).isEqualTo("POST");

        Yanit sepet = i.yontem("PUT", "/api/sepet", "");
        assertThat(sepet.kod).isEqualTo(405);
        assertThat(sepet.baslik("Allow")).isEqualTo("GET, POST");

        Yanit sepetKalem = i.get("/api/sepet/1");
        assertThat(sepetKalem.kod).isEqualTo(405);
        assertThat(sepetKalem.baslik("Allow")).isEqualTo("DELETE");

        Yanit takip = i.post("/api/takip/TK-1001");
        assertThat(takip.kod).isEqualTo(405);
        assertThat(takip.baslik("Allow")).isEqualTo("GET");

        assertThat(i.get("/api/gorevli/siparisler/S-1/kabul").baslik("Allow")).isEqualTo("POST");
        assertThat(saglik.json().get("hata").asText()).contains("POST");
    }

    // ---------------------------------------------------------------- girdi doğrulama (400)

    @Test
    void bozukSayilar400Doner() throws Exception {
        Istemci taha = ortam.taha();
        assertThat(taha.post("/api/sepet", "urunId", "abc").kod).isEqualTo(400);
        assertThat(taha.post("/api/sepet", "urunId", "1", "adet", "abc").kod).isEqualTo(400);
        assertThat(taha.post("/api/sepet", "urunId", "1", "adet", "1.5").kod).isEqualTo(400);
        assertThat(taha.post("/api/sepet", "urunId", "1", "adet", "0").kod).isEqualTo(400);
        assertThat(taha.post("/api/sepet", "urunId", "1", "adet", "-2").kod).isEqualTo(400);
        assertThat(taha.post("/api/sepet", "urunId", "1", "adet", "21").kod).isEqualTo(400);
        assertThat(taha.post("/api/sepet", "urunId", "99").kod).isEqualTo(400);
        assertThat(taha.post("/api/sepet").kod).isEqualTo(400);
        assertThat(taha.get("/api/sepet").json().get("kalemler")).isEmpty();

        Istemci admin = ortam.admin();
        assertThat(admin.post("/api/yonetici/bakiye", "kullaniciAdi", "taha", "tutar", "abc").kod).isEqualTo(400);
        assertThat(admin.post("/api/yonetici/bakiye", "kullaniciAdi", "taha", "tutar", "-5").kod).isEqualTo(400);
        assertThat(admin.post("/api/yonetici/bakiye", "kullaniciAdi", "taha", "tutar", "0").kod).isEqualTo(400);
        assertThat(admin.post("/api/yonetici/bakiye", "kullaniciAdi", "yokkimse", "tutar", "5").kod).isEqualTo(400);
        assertThat(admin.post("/api/yonetici/bakiye", "kullaniciAdi", "faruk", "tutar", "5").kod).isEqualTo(400);
        assertThat(taha.get("/api/cuzdan").json().get("bakiye").asInt()).isEqualTo(2500);
    }

    @Test
    void sepettenCikarmaIdempotentTir() throws Exception {
        Istemci taha = ortam.taha();
        taha.post("/api/sepet", "urunId", "1", "adet", "2");
        assertThat(taha.delete("/api/sepet/1").kod).isEqualTo(200);
        assertThat(taha.delete("/api/sepet/1").kod).isEqualTo(200);
        assertThat(taha.get("/api/sepet").json().get("kalemler")).isEmpty();
        assertThat(taha.delete("/api/sepet/77").kod).isEqualTo(400);
    }

    // ---------------------------------------------------------------- girişsiz takip + maskeleme

    @Test
    void girissizTakipDogruKodlaKisiselBilgileriMaskeleyerekDoner() throws Exception {
        String kod = takipKodu(ortam.taha(), "TK-1001");
        Yanit y = ortam.istemci().get("/api/takip/TK-1001?kod=" + kod);
        assertThat(y.kod).isEqualTo(200);
        JsonNode j = y.json();
        assertThat(j.get("takipNumarasi").asText()).isEqualTo("TK-1001");
        assertThat(j.get("durum").asText()).isEqualTo("TRANSFERDE");
        assertThat(j.get("icerik").asText()).isEqualTo("Kulaklık");
        assertThat(j.get("gonderici").asText()).isEqualTo("TK Ma****");
        assertThat(j.get("alici").asText()).isEqualTo("Ta** Gö**** Ka****");
        assertThat(j.get("aliciTelefon").asText()).isEqualTo("05*********");
        assertThat(j.get("aliciAdres").asText()).isEqualTo("Ma***** ****** / Malatya");
        assertThat(y.govde).doesNotContain("Taha").doesNotContain("Karaca").doesNotContain("05000000001")
            .doesNotContain("Merkez").doesNotContain("teslimKodu").doesNotContain("takipKodu");
        JsonNode hareketler = j.get("hareketler");
        assertThat(hareketler).hasSize(3);
        for (JsonNode h : hareketler) {
            assertThat(h.fieldNames()).toIterable().containsExactly("zaman", "durum", "konum", "aciklama");
        }
        assertThat(hareketler.get(0).get("durum").asText()).isEqualTo("Hazırlanıyor");
    }

    @Test
    void girissizTakipYanlisVeyaEksikKodda404Doner() throws Exception {
        String kod = takipKodu(ortam.taha(), "TK-1001");
        String yanlis = kod.equals("000000") ? "111111" : "000000";
        Istemci i = ortam.istemci();
        assertThat(i.get("/api/takip/TK-1001?kod=" + yanlis).kod).isEqualTo(404);
        assertThat(i.get("/api/takip/TK-1001").kod).isEqualTo(404);
        assertThat(i.get("/api/takip/TK-1001?kod=").kod).isEqualTo(404);
        assertThat(i.get("/api/takip/TK-9999?kod=" + kod).kod).isEqualTo(404);
        assertThat(i.get("/api/takip/abc?kod=" + kod).kod).isEqualTo(404);
        // TK-1002'nin kodu TK-1001 ile kullanilamaz
        Yanit y = i.get("/api/takip/TK-1002?kod=" + kod);
        assertThat(y.kod).isEqualTo(404);
        assertThat(y.govde).doesNotContain("Mehmet");
    }

    @Test
    void girissizTakipNumarasiKucukHarfleVeKodBosluklaKabulEder() throws Exception {
        String kod = takipKodu(ortam.taha(), "TK-1001");
        assertThat(ortam.istemci().get("/api/takip/tk-1001?kod=%20" + kod + "%20").kod).isEqualTo(200);
    }

    @Test
    void gorevliKargoListesiTakipVeTeslimKodlariniSizdirmaz() throws Exception {
        Yanit y = ortam.gorevli().get("/api/gorevli/kargolar");
        assertThat(y.kod).isEqualTo(200);
        assertThat(y.json()).hasSize(2);
        assertThat(y.govde).doesNotContain("takipKodu").doesNotContain("teslimKodu")
            .doesNotContain("1234").doesNotContain("5678");
    }

    @Test
    void musteriKargolarimiYalnizcaKendiKargolariniTakipKoduIleDoner() throws Exception {
        JsonNode liste = ortam.taha().get("/api/kargolarim").json();
        assertThat(liste).hasSize(1);
        assertThat(liste.get(0).get("takipNumarasi").asText()).isEqualTo("TK-1001");
        assertThat(liste.get(0).get("takipKodu").asText()).matches("[0-9]{6}");
        assertThat(liste.get(0).get("agirlikKg").asDouble()).isEqualTo(0.4);
        assertThat(liste.get(0).get("teslimAlan").isNull()).isTrue();
    }

    @Test
    void cuzdanVeBildirimJsonYapisi() throws Exception {
        Istemci taha = ortam.taha();
        JsonNode c = taha.get("/api/cuzdan").json();
        assertThat(c.get("bakiye").asInt()).isEqualTo(2500);
        assertThat(c.get("hareketler")).hasSize(1);
        assertThat(c.get("hareketler").get(0).get("tutar").asInt()).isEqualTo(2500);
        JsonNode b = taha.get("/api/bildirimler").json();
        assertThat(b.isArray()).isTrue();
        assertThat(b).isNotEmpty();
        assertThat(b.get(0).fieldNames()).toIterable().containsExactly("zaman", "mesaj", "okundu");
        assertThat(b.get(0).get("okundu").isBoolean()).isTrue();
    }

    private static String takipKodu(Istemci musteri, String no) throws Exception {
        for (JsonNode k : musteri.get("/api/kargolarim").json()) {
            if (k.get("takipNumarasi").asText().equals(no)) return k.get("takipKodu").asText();
        }
        throw new AssertionError(no + " bulunamadı");
    }
}
