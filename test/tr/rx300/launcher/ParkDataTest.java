package tr.rx300.launcher;

/** Sesli "park": önce ücretsiz (mağaza), sonra P+R, sonra ücretli. */
final class ParkDataTest {
    static void run() throws Exception {
        // Oberschleißheim istasyonu: P+R 0 m, ama 1 km'de ücretsiz mağaza otoparkı var → mağaza seçilmeli
        Object[] r = ParkData.best(48.2546, 11.5542);
        Check.eq("park: yakında ücretsiz varsa o", ParkData.rank((Integer) r[0]), 0);
        Check.ok("park: seçilen Oberschleißheim'da", ((String) r[2]).contains("Oberschleißheim"));

        // Marienplatz: şehir merkezinde mağaza (Lidl Elisenhof ~1 km) var → yine mağaza
        Check.eq("park: merkez → ücretsiz", ParkData.rank((Integer) ParkData.best(48.1374, 11.5755)[0]), 0);

        // Nürnberg: hiçbir kademe 10 km içinde değil → en yakın herhangi biri (çökmez, null değil)
        Object[] far = ParkData.best(49.4521, 11.0767);
        Check.ok("park: uzakta yine bir sonuç", far != null);

        // mesafe: Marienplatz → Stachus ~0,6 km
        double d = ParkData.dist(48.1374, 11.5755, 48.1390, 11.5660);
        Check.ok("park: mesafe hesabı (" + d + ")", d > 0.5 && d < 0.9);

        // ilk 3: Oberschleißheim'da üçü de ücretsiz, yakından uzağa; ilki best() ile aynı
        java.util.List<Object[]> t3 = ParkData.top(48.2546, 11.5542, 3);
        Check.eq("park ilk3: 3 sonuç", t3.size(), 3);
        Check.ok("park ilk3: ilki best() ile aynı", t3.get(0) == ParkData.best(48.2546, 11.5542));
        boolean sorted = true;
        for (int i = 1; i < 3; i++) {
            double a = ParkData.dist(48.2546, 11.5542, (Double) t3.get(i - 1)[4], (Double) t3.get(i - 1)[5]);
            double b = ParkData.dist(48.2546, 11.5542, (Double) t3.get(i)[4], (Double) t3.get(i)[5]);
            if ((Integer) t3.get(i)[0] == (Integer) t3.get(i - 1)[0] && b < a) sorted = false;
        }
        Check.ok("park ilk3: aynı türde yakından uzağa", sorted);

        // OSM ücretsiz otoparklar (res/raw/park_osm.txt)
        java.io.File f = new java.io.File("app/res/raw/park_osm.txt");
        Check.ok("park osm: dosya var", f.isFile());
        ParkData.load(new java.io.FileInputStream(f));
        Check.ok("park osm: 1000+ yer eklendi (" + ParkData.all().length + ")", ParkData.all().length > 1100);
        // Schloss Dachau önünde: ilk 3'te saray otoparkı
        boolean schloss = false;
        for (Object[] x : ParkData.top(48.2584, 11.4330, 3)) if (((String) x[1]).contains("Schloss Dachau")) schloss = true;
        Check.ok("park osm: Schloss Dachau ilk 3'te", schloss);
        Check.eq("park osm: Schloss Dachau'da ilk ücretsiz", ParkData.rank((Integer) ParkData.best(48.2584, 11.4330)[0]), 0);
        int badOsm = 0;
        for (Object[] x : ParkData.all()) {
            double la = (Double) x[4], lo = (Double) x[5];
            if (((String) x[1]).isEmpty() || la < 47.7 || la > 48.6 || lo < 11.0 || lo > 12.1) badOsm++;
        }
        Check.eq("park osm: bozuk satır yok", badOsm, 0);

        // veri bütünlüğü: her satırda tür, ad, adres, kural, enlem, boylam; koordinatlar Münih bölgesinde
        int bad = 0;
        for (Object[] x : ParkData.ROWS) {
            double la = (Double) x[4], lo = (Double) x[5];
            if (x.length != 6 || ((String) x[1]).isEmpty() || la < 47.9 || la > 48.4 || lo < 11.2 || lo > 11.9) bad++;
        }
        Check.eq("park: 152 satır", ParkData.ROWS.length, 152);
        Check.eq("park: bozuk satır yok", bad, 0);
    }
}
