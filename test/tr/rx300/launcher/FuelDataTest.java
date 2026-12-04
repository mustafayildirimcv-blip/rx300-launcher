package tr.rx300.launcher;

/** Benzin istasyonları (res/raw/fuel_osm.txt). */
final class FuelDataTest {
    static void run() throws Exception {
        FuelData.load(new java.io.FileInputStream("app/res/raw/fuel_osm.txt"));
        Object[][] a = FuelData.all();
        Check.ok("benzin: istasyon sayısı (" + a.length + ")", a.length > 300);
        java.util.List<Object[]> n = FuelData.nearest(48.1374, 11.5755, 15);
        Check.eq("benzin: 15 sonuç", n.size(), 15);
        double prev = -1;
        boolean sorted = true;
        for (Object[] r : n) {
            double d = ParkData.dist(48.1374, 11.5755, (Double) r[4], (Double) r[5]);
            if (d < prev) sorted = false;
            prev = d;
        }
        Check.ok("benzin: yakından uzağa sıralı", sorted);
        double d0 = ParkData.dist(48.1374, 11.5755, (Double) n.get(0)[4], (Double) n.get(0)[5]);
        Check.ok("benzin: Marienplatz'a en yakını 2,5 km içinde (" + Math.round(d0 * 1000) + " m, " + FuelData.title(n.get(0)) + ")", d0 < 2.5);
        boolean titled = true;
        for (Object[] r : a) if (FuelData.title(r).isEmpty()) titled = false;
        Check.ok("benzin: her istasyonun görünen adı var", titled);
        int h24 = 0;
        for (Object[] r : a) if ((Boolean) r[3]) h24++;
        Check.ok("benzin: 24 saat açık bilgisi (" + h24 + ")", h24 > 50);
    }
}
