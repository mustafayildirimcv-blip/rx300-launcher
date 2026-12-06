package tr.rx300.launcher;

/** Park verisi (OpenStreetMap) ve sesli "park" sırası: önce ücretsiz, sonra P+R, sonra ücretli. */
final class ParkDataTest {
    static void run() throws Exception {
        java.io.File f = new java.io.File("app/res/raw/park_osm.txt");
        Check.ok("park: veri dosyası var", f.isFile());
        Check.eq("park: yüklenmeden önce boş", ParkData.all().length, 0);
        ParkData.load(new java.io.FileInputStream(f));
        Object[][] all = ParkData.all();
        Check.ok("park: 1000+ yer (" + all.length + ")", all.length > 1000);

        int[] n = new int[4];
        int bad = 0;
        for (Object[] x : all) {
            int t = (Integer) x[0];
            double la = (Double) x[4], lo = (Double) x[5];
            if (t < 0 || t > 3 || ((String) x[1]).isEmpty() || ParkData.dist(48.1374, 11.5755, la, lo) > 40.5) bad++;
            else n[t]++;
        }
        Check.eq("park: bozuk ya da 40 km dışı satır yok", bad, 0);
        Check.ok("park: dört türün hepsi var", n[0] > 0 && n[1] > 0 && n[2] > 0 && n[3] > 0);

        // Kullanıcının bulduğu hata: dosyadaki "Lidl Maxvorstadt (Elisenhof)" noktasında müşteri otoparkı yok.
        // OSM'de 300 m içinde hiçbir mağaza müşteri otoparkı olmamalı.
        boolean lidlCenter = false;
        for (Object[] x : all)
            if ((Integer) x[0] == ParkData.SHOP && ParkData.dist(48.1412, 11.5618, (Double) x[4], (Double) x[5]) < 0.3) lidlCenter = true;
        Check.ok("park: merkezdeki sahte Lidl otoparkı yok", !lidlCenter);

        // Schloss Dachau önünde: ilk 3'te saray otoparkı, ilki ücretsiz
        boolean schloss = false;
        for (Object[] x : ParkData.top(48.2584, 11.4330, 3)) if (((String) x[1]).contains("Schloss Dachau")) schloss = true;
        Check.ok("park: Schloss Dachau ilk 3'te", schloss);
        Check.eq("park: Schloss Dachau'da ilk ücretsiz", ParkData.rank((Integer) ParkData.best(48.2584, 11.4330)[0]), 0);

        // ilk 3 öncelik sırasında: kademe azalmaz, aynı kademede yakından uzağa
        double la0 = 48.2600, lo0 = 11.4340;   // Dachau merkezi
        java.util.List<Object[]> t3 = ParkData.top(la0, lo0, 3);
        Check.eq("park ilk3: 3 sonuç", t3.size(), 3);
        boolean ordered = true;
        for (int i = 1; i < 3; i++) {
            int ra = ParkData.rank((Integer) t3.get(i - 1)[0]), rb = ParkData.rank((Integer) t3.get(i)[0]);
            double a = ParkData.dist(la0, lo0, (Double) t3.get(i - 1)[4], (Double) t3.get(i - 1)[5]);
            double b = ParkData.dist(la0, lo0, (Double) t3.get(i)[4], (Double) t3.get(i)[5]);
            if (rb < ra || (ra == rb && b < a)) ordered = false;
        }
        Check.ok("park ilk3: öncelik ve mesafe sırası", ordered);
        Check.eq("park: Dachau'da ilk ücretsiz", ParkData.rank((Integer) t3.get(0)[0]), 0);

        // uzakta (Nürnberg) çökmez, yine bir sonuç verir
        Check.ok("park: uzakta yine bir sonuç", ParkData.best(49.4521, 11.0767) != null);

        double d = ParkData.dist(48.1374, 11.5755, 48.1390, 11.5660);
        Check.ok("park: mesafe hesabı (" + d + ")", d > 0.5 && d < 0.9);
    }
}
