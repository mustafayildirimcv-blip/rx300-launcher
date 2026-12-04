package tr.rx300.launcher;

import java.io.File;
import java.util.List;

final class AddressIndexTest {
    static AddressIndex ix;

    static String first(String q) {
        List<AddressIndex.Hit> r = ix.search(q, 48.25, 11.55, 5);
        return r.isEmpty() ? null : r.get(0).title;
    }

    static void starts(String q, String want) {
        String got = first(q);
        Check.ok("\"" + q + "\" → " + want + " (gelen: " + got + ")", got != null && got.startsWith(want));
    }

    static void run() throws Exception {
        Check.section("Adres: normalleştirme");
        Check.eq("ß", AddressIndex.norm("Straße"), "str");
        Check.eq("strasse", AddressIndex.norm("strasse"), "str");
        Check.eq("strase", AddressIndex.norm("strase"), "str");
        Check.eq("ü/ue/u", AddressIndex.norm("Münchner") + AddressIndex.norm("Muenchner") + AddressIndex.norm("Munchner"), "munchnermunchnermunchner");
        Check.eq("ä/ae", AddressIndex.norm("Märzstr") + "|" + AddressIndex.norm("Maerzstr"), "marzstr|marzstr");
        Check.eq("ß/ss/s", AddressIndex.norm("Schleißheim") + "|" + AddressIndex.norm("schleissheim") + "|" + AddressIndex.norm("schleisheim"), "schleisheim|schleisheim|schleisheim");
        Check.eq("Türkçe harf", AddressIndex.norm("Şişli Çağ İı"), "sisli cag ii");
        Check.eq("noktalama", AddressIndex.norm("  Am  Stadtpark-Weg, 3a "), "am stadtpark weg 3a");
        File f = TestData.file("adres_oberbayern_v2.bin");
        if (f == null) {
            Check.skip("adres_oberbayern_v2.bin yok");
            return;
        }
        long t0 = System.nanoTime();
        ix = new AddressIndex(f);
        long ms = (System.nanoTime() - t0) / 1000000;
        Check.section("Adres: dosya (" + ix.size() + " kayıt, " + ms + " ms)");
        Check.ok("kayıt sayısı > 80 bin", ix.size() > 80000);
        Check.ok("yükleme < 500 ms (masaüstü)", ms < 500);
        Check.section("Adres: arama");
        starts("bayerstrase 5", "Bayerstraße 5");
        starts("bayerstr 5", "Bayerstraße 5");
        starts("leopoldstr 10", "Leopoldstraße 10");
        starts("Leopoldstraße 10", "Leopoldstraße 10");
        starts("munchner freiheit", "Münchner Freiheit");
        starts("muenchner freiheit", "Münchner Freiheit");
        starts("schleisheimer", "Schleißheimer");
        starts("dachau", "Dachau");
        starts("garchin", "Garching");
        starts("gruenwald", "Grünwald");
        starts("straslach", "Straßlach");
        starts("fussen", "Füssen");
        List<AddressIndex.Hit> pc = ix.search("80802", 48.25, 11.55, 5);
        Check.ok("posta kodu 80802 → sonuç", !pc.isEmpty() && pc.get(0).sub.contains("80802"));
        Check.section("Adres: sıralama ve sınırlar");
        List<AddressIndex.Hit> d = ix.search("bayerstr", 48.14, 11.56, 5);
        Check.ok("yakındaki önce (München)", !d.isEmpty() && d.get(0).sub.contains("München"));
        Check.ok("mesafe dolu", !d.isEmpty() && d.get(0).km >= 0);
        Check.ok("en fazla 5 sonuç", ix.search("haupt", 48.14, 11.56, 5).size() <= 5);
        Check.eq("boş sorgu", ix.search("", 48.25, 11.55, 5).size(), 0);
        Check.eq("sadece boşluk", ix.search("   ", 48.25, 11.55, 5).size(), 0);
        Check.eq("anlamsız", ix.search("qqxxzz", 48.25, 11.55, 5).size(), 0);
        Check.ok("konumsuz arama çalışır", !ix.search("dachau", Double.NaN, Double.NaN, 5).isEmpty());
        List<AddressIndex.Hit> hn = ix.search("bayerstr 5", 48.14, 11.56, 6);
        Check.ok("tam numara önce, sonra 5x", hn.size() >= 2 && hn.get(0).title.endsWith(" 5") && hn.get(1).title.contains(" 5"));
        Check.section("Adres: hız");
        String[] qs = {"leopold", "bayerstrase 5", "dachau", "munchner freiheit", "str", "a", "haupt", "kirch 3", "80802", "garchin"};
        t0 = System.nanoTime();
        for (int r = 0; r < 5; r++) for (String q : qs) ix.search(q, 48.25, 11.55, 12);
        double per = (System.nanoTime() - t0) / 1e6 / (5 * qs.length);
        Check.ok(String.format("sorgu başına %.1f ms < 15 ms (masaüstü)", per), per < 15);
    }
}
