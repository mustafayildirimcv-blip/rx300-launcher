package tr.rx300.launcher;

/**
 * Yaklaşan viraj (Android'siz, test edilebilir): rota üzerinde aracın önündeki yolun ne kadar ve hangi
 * yöne döndüğünü -1 (sola) … +1 (sağa) arasında verir. Ufuk çizgisi bu değere göre kıvrılır.
 * Yakın ve keskin viraj güçlü, uzak ya da hafif viraj zayıf etki eder.
 */
final class HorizonBend {
    static final double NEAR = 40, FAR = 320, STEP = 20, SEG = 25;
    static final double FULL_DEG = 75;      // bu kadar dönüş = tam kıvrım
    static final double MIN_DEG = 12;       // altı yok sayılır (yol kıvrımı / GPS titremesi)

    private HorizonBend() { }

    /** lat/lon/cum: rota noktaları ve baştan metre; pos: araç rotada kaç metrede. */
    static double target(double[] lat, double[] lon, double[] cum, double pos) {
        if (lat == null || lat.length < 2 || cum == null || cum.length != lat.length) return 0;
        double len = cum[cum.length - 1];
        if (!(pos >= 0) || pos + NEAR + SEG > len) return 0;
        double h0 = bearing(lat, lon, cum, pos, pos + SEG);
        if (Double.isNaN(h0)) return 0;
        double best = 0;
        for (double d = NEAR; d <= FAR && pos + d + SEG <= len; d += STEP) {
            double h = bearing(lat, lon, cum, pos + d, pos + d + SEG);
            if (Double.isNaN(h)) continue;
            double diff = RoutePlan.norm(h - h0);
            if (Math.abs(diff) < MIN_DEG) continue;
            double strength = Math.min(1, Math.abs(diff) / FULL_DEG);
            double near = 1 - (d - NEAR) / (FAR - NEAR) * 0.75;      // uzakta en fazla %25'e iner
            double v = Math.signum(diff) * strength * near;
            if (Math.abs(v) > Math.abs(best)) best = v;
        }
        return best;
    }

    /** a → b metreleri arasındaki yön (derece, kuzey 0, saat yönü); bulunamazsa NaN. */
    static double bearing(double[] lat, double[] lon, double[] cum, double a, double b) {
        double[] p = at(lat, lon, cum, a), q = at(lat, lon, cum, b);
        double kx = Math.cos(Math.toRadians((p[0] + q[0]) / 2));
        double dx = (q[1] - p[1]) * kx, dy = q[0] - p[0];
        if (Math.abs(dx) < 1e-9 && Math.abs(dy) < 1e-9) return Double.NaN;
        return (Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360;
    }

    static double[] at(double[] lat, double[] lon, double[] cum, double s) {
        int lo = 0, hi = cum.length - 1;
        if (s <= cum[0]) return new double[]{lat[0], lon[0]};
        if (s >= cum[hi]) return new double[]{lat[hi], lon[hi]};
        while (hi - lo > 1) {
            int m = (lo + hi) >>> 1;
            if (cum[m] <= s) lo = m;
            else hi = m;
        }
        double seg = cum[hi] - cum[lo], t = seg > 0 ? (s - cum[lo]) / seg : 0;
        return new double[]{lat[lo] + (lat[hi] - lat[lo]) * t, lon[lo] + (lon[hi] - lon[lo]) * t};
    }

    /** Kare başına yumuşatma: mevcut → hedef, yaklaşık 0,6 sn'de oturur. */
    static double ease(double cur, double target, long dtMs) {
        double k = 1 - Math.exp(-Math.max(0, Math.min(200, dtMs)) / 220.0);
        return cur + (target - cur) * k;
    }
}
