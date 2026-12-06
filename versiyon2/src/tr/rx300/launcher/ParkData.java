package tr.rx300.launcher;

/**
 * Münih ve çevresi park yerleri. Veri res/raw/park_osm.txt içinde, tamamı OpenStreetMap'ten (ODbL):
 * mağaza müşteri otoparkları, ücretsiz herkese açık otoparklar, P+R ve OSM ile doğrulanmış ücretli otoparklar.
 * tür: 0 P+R, 1 ücretli, 2 mağaza müşteri otoparkı, 3 ücretsiz herkese açık.
 */
final class ParkData {
    static final int PR = 0, PAID = 1, SHOP = 2, FREE = 3; // FREE: OSM'den ücretsiz herkese açık otopark (süreli ya da levhada)

    /** Kodda sabit yer yok: hepsi dosyadan yüklenir (yüklenmeden önce boş). */
    static final Object[][] ROWS = new Object[0][];

    /** Bir kademede en yakın yer bu mesafeden uzaksa sonraki kademeye geçilir (km). */
    static final double TIER_MAX_KM = 10;

    /** Sesli "park" için sıra: 0 ücretsiz (mağaza + OSM ücretsiz), 1 P+R, 2 ücretli. */
    static int rank(int type) {
        return type == SHOP || type == FREE ? 0 : type == PR ? 1 : 2;
    }

    // ---- Tüm veri: kullanıcının listesi (ROWS) + OSM'den ücretsiz otoparklar (res/raw/park_osm.txt, yüklenince)
    private static volatile Object[][] all = ROWS;

    static Object[][] all() {
        return all;
    }

    /** OSM listesini oku (satır: tür \t ad \t adres \t kural \t enlem \t boylam; # yorum). */
    static synchronized void load(java.io.InputStream in) throws java.io.IOException {
        if (all != ROWS) return;
        java.util.ArrayList<Object[]> l = new java.util.ArrayList<>();
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8"));
        String line;
        while ((line = r.readLine()) != null) {
            if (line.isEmpty() || line.charAt(0) == '#') continue;
            String[] f = line.split("\t", -1);
            if (f.length < 6) continue;
            try {
                l.add(new Object[]{Integer.parseInt(f[0]), f[1], f[2], f[3], Double.parseDouble(f[4]), Double.parseDouble(f[5])});
            } catch (NumberFormatException ignored) {
            }
        }
        all = l.toArray(new Object[0][]);
    }

    /** Önceliğe göre seçilen park yeri (ilk 3'ün ilki). */
    static Object[] best(double lat, double lon) {
        java.util.List<Object[]> t = top(lat, lon, 1);
        return t.isEmpty() ? null : t.get(0);
    }

    /**
     * Öncelik sırasına göre ilk n yer: önce 10 km içindeki ücretsizler (yakından uzağa), sonra P+R, sonra ücretli;
     * en sonda 10 km dışındakiler mesafeye göre.
     */
    static java.util.List<Object[]> top(double lat, double lon, int n) {
        final Object[][] a = all;
        final int len = a.length;
        // her yerin mesafesi ve kademesi bir kez hesaplanır (sıralama içinde tekrar trigonometri yok)
        final double[] d = new double[len];
        final int[] t = new int[len];
        Integer[] idx = new Integer[len];
        for (int i = 0; i < len; i++) {
            d[i] = dist(lat, lon, (Double) a[i][4], (Double) a[i][5]);
            t[i] = d[i] <= TIER_MAX_KM ? rank((Integer) a[i][0]) : 9;
            idx[i] = i;
        }
        java.util.Arrays.sort(idx, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer x, Integer y) {
                return t[x] != t[y] ? Integer.compare(t[x], t[y]) : Double.compare(d[x], d[y]);
            }
        });
        java.util.ArrayList<Object[]> out = new java.util.ArrayList<>(Math.min(n, len));
        for (int i = 0; i < Math.min(n, len); i++) out.add(a[idx[i]]);
        return out;
    }

    /** İki nokta arası kuş uçuşu mesafe (km). */
    static double dist(double la1, double lo1, double la2, double lo2) {
        double r = 6371, dLa = Math.toRadians(la2 - la1), dLo = Math.toRadians(lo2 - lo1);
        double a = Math.sin(dLa / 2) * Math.sin(dLa / 2)
                + Math.cos(Math.toRadians(la1)) * Math.cos(Math.toRadians(la2)) * Math.sin(dLo / 2) * Math.sin(dLo / 2);
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private ParkData() {
    }
}
