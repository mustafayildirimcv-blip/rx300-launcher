package tr.rx300.launcher;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Benzin istasyonları (res/raw/fuel_osm.txt, tools/fuelgen.py ile OSM'den).
 * Satır: {ad, marka, adres, 24 saat (Boolean), lat (Double), lon (Double)}. Saf Java.
 */
final class FuelData {
    private FuelData() {
    }

    private static Object[][] all = new Object[0][];

    static Object[][] all() {
        return all;
    }

    static void load(InputStream in) throws java.io.IOException {
        ArrayList<Object[]> rows = new ArrayList<>();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String line;
        while ((line = r.readLine()) != null) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\t", -1);
            if (f.length < 6) continue;
            try {
                String hours = f.length >= 7 ? f[6].trim() : "";
                boolean h24 = "1".equals(f[3]) || "24/7".equals(hours);
                rows.add(new Object[]{f[0], f[1], f[2], h24, Double.parseDouble(f[4]), Double.parseDouble(f[5]), hours});
            } catch (NumberFormatException ignored) {
                // bozuk satır
            }
        }
        all = rows.toArray(new Object[0][]);
    }

    /** Ekranda görünecek başlık: marka varsa marka, yoksa ad. */
    static String title(Object[] r) {
        String b = (String) r[1], n = (String) r[0];
        if (b.isEmpty()) return n;
        if (n.isEmpty() || n.equalsIgnoreCase(b) || n.toLowerCase().contains(b.toLowerCase())) return b;
        return b;
    }

    /** Konuma en yakın n istasyon, yakından uzağa. */
    static List<Object[]> nearest(final double lat, final double lon, int n) {
        final Object[][] a = all;
        final double[] d = new double[a.length];
        Integer[] idx = new Integer[a.length];
        for (int i = 0; i < a.length; i++) {
            d[i] = ParkData.dist(lat, lon, (Double) a[i][4], (Double) a[i][5]);
            idx[i] = i;
        }
        Arrays.sort(idx, new Comparator<Integer>() {
            @Override
            public int compare(Integer x, Integer y) {
                return Double.compare(d[x], d[y]);
            }
        });
        ArrayList<Object[]> out = new ArrayList<>();
        for (int i = 0; i < Math.min(n, idx.length); i++) out.add(a[idx[i]]);
        return out;
    }
}
