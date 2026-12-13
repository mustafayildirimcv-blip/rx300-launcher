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
        runSyntheticRxa2Tests();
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
        starts("5 bayerstr", "Bayerstraße 5");
        starts("senefelderstra", "Senefelderstraße");
        starts("senefelderstrass", "Senefelderstraße");
        starts("7 senefelder", "Senefelderstraße 7");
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

    /** Harici adres_oberbayern_v2.bin olmasa da stra/strass, tire ve önce-numara aramalarını doğrular. */
    private static void runSyntheticRxa2Tests() throws Exception {
        Check.section("Adres: sentetik RXA2 (stra/strass & önce numara)");
        File tmp = File.createTempFile("rx300_addr_", ".bin");
        tmp.deleteOnExit();
        String[] keysArr = {
                " senefelderstr | munchen 80336 ",
                " franz joseph straus ring | munchen 80539 ",
                " straslach | straslach 82064 "
        };
        String[][] dispArr = {
                {"Senefelderstraße", "München", "80336"},
                {"Franz-Joseph-Strauß-Ring", "München", "80539"},
                {"Straßlach", "Straßlach", "82064"}
        };
        java.io.ByteArrayOutputStream kb = new java.io.ByteArrayOutputStream();
        int[] keyOff = new int[4];
        for (int i = 0; i < 3; i++) {
            keyOff[i] = kb.size();
            kb.write(keysArr[i].getBytes("ISO-8859-1"));
            kb.write('\n');
        }
        keyOff[3] = kb.size();
        java.io.ByteArrayOutputStream db = new java.io.ByteArrayOutputStream();
        int[] dispOff = new int[3];
        for (int i = 0; i < 3; i++) {
            dispOff[i] = db.size();
            for (int c = 0; c < 3; c++) {
                db.write(dispArr[i][c].getBytes("UTF-8"));
                db.write(0);
            }
        }
        java.io.ByteArrayOutputStream hb = new java.io.ByteArrayOutputStream();
        java.io.DataOutputStream hdos = new java.io.DataOutputStream(hb);
        int off0 = hb.size();
        hdos.writeUTF("7"); hdos.writeInt(48135000); hdos.writeInt(11558000);
        int off1 = hb.size();
        hdos.writeUTF("15"); hdos.writeInt(48144000); hdos.writeInt(11580000);
        hdos.flush();

        java.io.DataOutputStream dos = new java.io.DataOutputStream(new java.io.FileOutputStream(tmp));
        try {
            dos.write("RXA2".getBytes("US-ASCII"));
            dos.writeInt(3); dos.writeInt(kb.size()); dos.writeInt(db.size()); dos.writeInt(hb.size());
            dos.writeByte(0); dos.writeByte(0); dos.writeByte(2);
            dos.writeInt(48135000); dos.writeInt(48144000); dos.writeInt(48000000);
            dos.writeInt(11558000); dos.writeInt(11580000); dos.writeInt(11500000);
            dos.writeInt(off0); dos.writeInt(off1); dos.writeInt(0);
            dos.writeChar(1); dos.writeChar(1); dos.writeChar(0);
            for (int x : keyOff) dos.writeInt(x);
            for (int x : dispOff) dos.writeInt(x);
            dos.write(kb.toByteArray());
            dos.write(db.toByteArray());
            dos.write(hb.toByteArray());
        } finally {
            dos.close();
        }

        ix = new AddressIndex(tmp);
        starts("senefeld", "Senefelderstraße");
        starts("Senefelderstr", "Senefelderstraße");
        starts("Senefelderstra", "Senefelderstraße");
        starts("Senefelderstras", "Senefelderstraße");
        starts("Senefelderstrass", "Senefelderstraße");
        starts("Senefelderstraße", "Senefelderstraße");
        starts("7 senef", "Senefelderstraße 7");
        starts("7 senefelderstra", "Senefelderstraße 7");
        starts("15 franz", "Franz-Joseph-Strauß-Ring 15");
        starts("franz-joseph 15", "Franz-Joseph-Strauß-Ring 15");
        starts("straslach", "Straßlach");
        Check.eq("tek başına numara boş", ix.search("7", 48.14, 11.56, 5).size(), 0);
        ix = null;
    }
}
