package tr.rx300.launcher;

final class HorizonBendTest {
    /** Kuzeye düz giden, `turnAt` metrede `deg` derece dönen yapay rota (metre ızgarası, Münih enlemi). */
    private static double[][] route(double turnAt, double deg, double total) {
        int n = (int) (total / 5) + 1;
        double[] la = new double[n], lo = new double[n], cum = new double[n];
        double lat = 48.137, lon = 11.575, h = 0;
        double kx = 111320 * Math.cos(Math.toRadians(lat)), ky = 110540;
        for (int i = 0; i < n; i++) {
            double s = i * 5.0;
            la[i] = lat;
            lo[i] = lon;
            cum[i] = s;
            if (s >= turnAt && s < turnAt + 20) h += deg / 4;      // 20 m'de dönüş
            lat += 5 * Math.cos(Math.toRadians(h)) / ky;
            lon += 5 * Math.sin(Math.toRadians(h)) / kx;
        }
        return new double[][]{la, lo, cum};
    }

    static void run() {
        Check.section("Ufuk kıvrımı");
        double[][] r = route(150, 90, 800);
        double right = HorizonBend.target(r[0], r[1], r[2], 0);
        Check.ok("sağa viraj: pozitif", right > 0.5);
        r = route(150, -90, 800);
        Check.ok("sola viraj: negatif", HorizonBend.target(r[0], r[1], r[2], 0) < -0.5);
        r = route(1000, 90, 1200);
        Check.near("düz yol: kıvrım yok", HorizonBend.target(r[0], r[1], r[2], 0), 0, 1e-9);
        r = route(150, 6, 800);
        Check.near("hafif kıvrım yok sayılır", HorizonBend.target(r[0], r[1], r[2], 0), 0, 1e-9);
        r = route(330, 90, 800);
        double far = HorizonBend.target(r[0], r[1], r[2], 0);
        Check.ok("uzak viraj daha zayıf", far > 0 && far < right);
        r = route(150, 30, 800);
        double soft = HorizonBend.target(r[0], r[1], r[2], 0);
        Check.ok("yumuşak viraj daha zayıf", soft > 0 && soft < right);
        Check.near("rota sonu: 0", HorizonBend.target(r[0], r[1], r[2], 790), 0, 1e-9);
        Check.near("rota yok: 0", HorizonBend.target(null, null, null, 0), 0, 1e-9);
        double e = HorizonBend.ease(0, 1, 16);
        Check.ok("yumuşatma: küçük adım", e > 0 && e < 0.15);
        Check.ok("yumuşatma: sonunda oturur", HorizonBend.ease(0.99, 1, 200) > 0.99);
    }
}
