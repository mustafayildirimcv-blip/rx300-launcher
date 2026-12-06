package tr.rx300.launcher;

/**
 * Sürüş sırasında rota takibi: konumu rotaya oturtur, sıradaki manevra ve mesafe,
 * sesli uyarı zamanları, yoldan çıkma (yeniden hesaplama) ve varış. Saf Java.
 */
final class NavSession {
    final RoutePlan plan;
    double progress;           // rota başından metre
    double offM;               // rotaya uzaklık
    int next;                  // sıradaki manevra (plan.mans indeksi)
    private int idx;           // son eşleşen çizgi parçası
    private int offCount;
    private int spokenFor = -1, spokenStage = 9;
    boolean arrived;
    double snapLat, snapLon;   // rotaya oturtulmuş konum (ok burada çizilir)

    static final double OFF_ROUTE_M = 45;

    NavSession(RoutePlan p) {
        plan = p;
    }

    static final class Update {
        String speak;          // söylenecek cümle (yoksa null)
        boolean reroute;       // yoldan çıkıldı: yeniden hesapla
        boolean arrived;
    }

    RoutePlan.Man nextMan() {
        return next < plan.mans.size() ? plan.mans.get(next) : null;
    }

    double distToNext() {
        RoutePlan.Man m = nextMan();
        return m == null ? 0 : Math.max(0, m.at - progress);
    }

    double remainingM() {
        return Math.max(0, plan.length - progress);
    }

    double remainingS() {
        return plan.remainingTime(progress);
    }

    /** Konum güncellemesi (saniyede bir). speed m/sn. */
    Update update(double lat, double lon, double speed) {
        Update u = new Update();
        if (arrived) return u;
        int n = plan.lat.length;
        // pencere içinde en yakın parça
        int lo = Math.max(0, idx - 3), hi = Math.min(n - 2, idx + 60);
        double best = Double.MAX_VALUE, bestProg = progress, bLat = lat, bLon = lon;
        int bestI = idx;
        double kx = Math.cos(Math.toRadians(lat)) * 111320.0, ky = 110540.0;
        for (int pass = 0; pass < 2 && best > OFF_ROUTE_M; pass++) {
            if (pass == 1) { lo = 0; hi = n - 2; }        // pencerede yoksa bütün rota (ör. GPS sıçraması)
            for (int i = lo; i <= hi; i++) {
                double x1 = (plan.lon[i] - lon) * kx, y1 = (plan.lat[i] - lat) * ky;
                double x2 = (plan.lon[i + 1] - lon) * kx, y2 = (plan.lat[i + 1] - lat) * ky;
                double dx = x2 - x1, dy = y2 - y1, L2 = dx * dx + dy * dy;
                double t = L2 == 0 ? 0 : Math.max(0, Math.min(1, -(x1 * dx + y1 * dy) / L2));
                double px = x1 + t * dx, py = y1 + t * dy, d = Math.sqrt(px * px + py * py);
                // geri gitmeyi caydır (kesişen/yakın rota parçaları)
                double prog = plan.cum[i] + t * (plan.cum[i + 1] - plan.cum[i]);
                double score = d + (prog < progress - 30 ? 25 : 0);
                if (score < best) {
                    best = score;
                    bestI = i;
                    bestProg = prog;
                    bLat = lat + py / ky;
                    bLon = lon + px / kx;
                }
            }
        }
        offM = best;
        if (best > OFF_ROUTE_M) {
            if (++offCount >= 3 && speed > 1.0) {
                u.reroute = true;
                offCount = 0;
            }
            return u;
        }
        offCount = 0;
        idx = bestI;
        progress = Math.max(progress - 5, bestProg);
        snapLat = bLat;
        snapLon = bLon;
        while (next < plan.mans.size() - 1 && plan.mans.get(next).at < progress - 5) {
            next++;
        }
        if (remainingM() < 25) {
            arrived = true;
            u.arrived = true;
            u.speak = "Hedefe vardınız";
            return u;
        }
        // sesli uyarılar: uzak (otoyolda 1500/600, şehirde 500), yakın (~8 sn), şimdi (~3 sn)
        RoutePlan.Man m = nextMan();
        if (m == null) return u;
        double d = m.at - progress, v = Math.max(speed, 5);
        double near = Math.max(80, v * 9), now = Math.max(25, v * 3.5);
        int stage = d <= now ? 0 : d <= near ? 1 : d <= (v > 22 ? 1500 : 500) ? 2 : 9;
        if (spokenFor != next) {
            spokenFor = next;
            spokenStage = 9;
        }
        if (stage < spokenStage) {
            spokenStage = stage;
            if (stage == 2 && d < near * 1.5) return u;     // uzak uyarıya çok yakınsa atla, yakını bekle
            String verb = m.verb();
            if (m.type == RoutePlan.ARRIVE) {
                u.speak = stage == 0 ? null : RoutePlan.distPhrase(d) + " hedefe varacaksınız";
            } else if (stage == 0) {
                u.speak = "Şimdi " + lower(verb);
            } else {
                String s = RoutePlan.distPhrase(d) + " " + lower(verb);
                if (m.road != null && !m.road.isEmpty() && stage == 1) s += ", " + m.road;
                u.speak = s;
            }
        }
        return u;
    }

    private static String lower(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toLowerCase(new java.util.Locale("tr", "TR")) + s.substring(1);
    }
}
