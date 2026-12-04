package tr.rx300.launcher;

/** Sesli "park": önce ücretsiz (mağaza), sonra P+R, sonra ücretli. */
final class ParkDataTest {
    static void run() {
        // Oberschleißheim istasyonu: P+R 0 m, ama 1 km'de ücretsiz mağaza otoparkı var → mağaza seçilmeli
        Object[] r = ParkData.best(48.2546, 11.5542);
        Check.eq("park: yakında ücretsiz varsa o", r[0], ParkData.SHOP);
        Check.ok("park: seçilen Oberschleißheim'da", ((String) r[2]).contains("Oberschleißheim"));

        // Marienplatz: şehir merkezinde mağaza (Lidl Elisenhof ~1 km) var → yine mağaza
        Check.eq("park: merkez → ücretsiz", ParkData.best(48.1374, 11.5755)[0], ParkData.SHOP);

        // Nürnberg: hiçbir kademe 10 km içinde değil → en yakın herhangi biri (çökmez, null değil)
        Object[] far = ParkData.best(49.4521, 11.0767);
        Check.ok("park: uzakta yine bir sonuç", far != null);

        // mesafe: Marienplatz → Stachus ~0,6 km
        double d = ParkData.dist(48.1374, 11.5755, 48.1390, 11.5660);
        Check.ok("park: mesafe hesabı (" + d + ")", d > 0.5 && d < 0.9);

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
