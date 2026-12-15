package tr.rx300.launcher;

import java.util.ArrayList;
import java.util.Locale;

/** Hesaplanmış rota: çizgi, mesafe/süre dizileri ve manevralar (Türkçe yönergeler). Saf Java. */
final class RoutePlan {
    // manevra türleri
    static final int TURN = 0, SLIGHT = 1, SHARP = 2, KEEP = 3, EXIT = 4, ROUND = 5, ARRIVE = 6, UTURN = 7;

    static final class Man {
        int type;
        boolean right;
        int exit;        // döner kavşak çıkış numarası
        double at;       // rota başından metre
        String road = "";
        int idx;         // çizgideki nokta

        /** Kısa yönerge: "Sağa dönün". */
        String verb() {
            if (Lang.en) return verbEn();
            String side = right ? "sağa" : "sola";
            switch (type) {
                case SLIGHT: return "Hafif " + side + " dönün";
                case SHARP: return "Keskin " + side + " dönün";
                case KEEP: return (right ? "Sağdan" : "Soldan") + " devam edin";
                case EXIT: return (right ? "Sağdaki" : "Soldaki") + " çıkışa girin";
                case ROUND: return "Döner kavşakta " + exit + ". çıkıştan çıkın";
                case ARRIVE: return "Hedefe vardınız";
                case UTURN: return "Geri dönün";
                default: return (right ? "Sağa" : "Sola") + " dönün";
            }
        }

        String verbEn() {
            String side = right ? "right" : "left";
            switch (type) {
                case SLIGHT: return "Turn slightly " + side;
                case SHARP: return "Turn sharp " + side;
                case KEEP: return "Keep " + side;
                case EXIT: return "Take the exit on the " + side;
                case ROUND: return "At the roundabout, take the " + exit + (exit == 1 ? "st" : exit == 2 ? "nd" : exit == 3 ? "rd" : "th") + " exit";
                case ARRIVE: return "You have arrived";
                case UTURN: return "Make a U-turn";
                default: return "Turn " + side;
            }
        }
    }

    double[] lat, lon, cum, tleft;   // nokta başına: konum, baştan metre, sona kalan saniye
    final ArrayList<Man> mans = new ArrayList<>();
    double length, timeS;
    String destName = "";
    double destLat, destLon;

    double remainingTime(double progress) {
        int i = indexAt(progress);
        if (i >= cum.length - 1) return 0;
        double seg = cum[i + 1] - cum[i], f = seg <= 0 ? 0 : (progress - cum[i]) / seg;
        return tleft[i] + (tleft[i + 1] - tleft[i]) * f;
    }

    int indexAt(double progress) {
        int lo = 0, hi = cum.length - 1;
        while (lo < hi) {
            int m = (lo + hi + 1) >>> 1;
            if (cum[m] <= progress) lo = m;
            else hi = m - 1;
        }
        return lo;
    }

    // ---------------------------------------------------------------- oluşturma

    static RoutePlan build(RouteGraph gr, RouteGraph.Path p) {
        RoutePlan r = new RoutePlan();
        ArrayList<double[]> pts = new ArrayList<>();      // lat, lon, zaman payı (sn)
        int n = p.steps.size();
        int[] junction = new int[n];                      // adımın bittiği nokta indeksi
        for (int i = 0; i < n; i++) {
            RouteGraph.Step st = p.steps.get(i);
            double[][] g = gr.geom(st.edge);
            double[] la = g[0], lo = g[1];
            double len = gr.edgeLenM10(st.edge) / 10.0;
            int cost = gr.edgeCost(st.edge, st.rev);
            double sec = Math.max(0, cost) / 10.0;
            // adım içinde kenar başından (from) ölçülen [a,b] aralığı
            double a = 0, b = len;
            if (i == 0) {
                if (!st.rev) a = p.start.along; else b = p.start.along;
            }
            if (i == n - 1) {
                if (!st.rev) b = p.end.along; else a = p.end.along;
            }
            if (n == 1) {
                a = Math.min(p.start.along, p.end.along);
                b = Math.max(p.start.along, p.end.along);
            }
            ArrayList<double[]> seg = cut(la, lo, a, b);
            if (st.rev) java.util.Collections.reverse(seg);
            double share = len > 0 ? sec / len : 0;           // sn/m
            for (int k = 0; k < seg.size(); k++) {
                double[] q = seg.get(k);
                if (!pts.isEmpty() && k == 0) {
                    double[] last = pts.get(pts.size() - 1);
                    if (Math.abs(last[0] - q[0]) < 1e-7 && Math.abs(last[1] - q[1]) < 1e-7) {
                        continue;
                    }
                }
                pts.add(new double[]{q[0], q[1], share});
            }
            junction[i] = pts.size() - 1;
        }
        int m = pts.size();
        r.lat = new double[m];
        r.lon = new double[m];
        r.cum = new double[m];
        r.tleft = new double[m];
        double[] rate = new double[m];
        for (int i = 0; i < m; i++) {
            r.lat[i] = pts.get(i)[0];
            r.lon[i] = pts.get(i)[1];
            rate[i] = pts.get(i)[2];
            if (i > 0) r.cum[i] = r.cum[i - 1] + dist(r.lat[i - 1], r.lon[i - 1], r.lat[i], r.lon[i]);
        }
        r.length = m > 0 ? r.cum[m - 1] : 0;
        for (int i = m - 2; i >= 0; i--) r.tleft[i] = r.tleft[i + 1] + (r.cum[i + 1] - r.cum[i]) * rate[i + 1];
        r.timeS = m > 0 ? r.tleft[0] : 0;

        // manevralar
        for (int i = 0; i < n - 1; i++) {
            RouteGraph.Step in = p.steps.get(i), out = p.steps.get(i + 1);
            int v = in.rev ? gr.from(in.edge) : gr.to(in.edge);
            boolean rin = gr.roundabout(in.edge), rout = gr.roundabout(out.edge);
            if (rin) continue;                             // döner kavşak içi/çıkışı girişte anlatılır
            double bIn = norm(gr.bearingFrom(in.edge, !in.rev) + 180);
            double bOut = gr.bearingFrom(out.edge, out.rev);
            double ang = norm(bOut - bIn);
            Man mn = new Man();
            mn.idx = junction[i];
            mn.at = r.cum[Math.min(junction[i], m - 1)];
            if (rout) {
                int exit = 0, j = i + 1;
                for (; j < n && gr.roundabout(p.steps.get(j).edge); j++) {
                    RouteGraph.Step st = p.steps.get(j);
                    int node = st.rev ? gr.from(st.edge) : gr.to(st.edge);
                    for (int ae : gr.outArcs(node)) {
                        if (!gr.roundabout(ae & 0x7FFFFFFF)) {
                            exit++;
                            break;
                        }
                    }
                }
                mn.type = ROUND;
                mn.exit = Math.max(1, exit);
                mn.right = true;
                mn.road = j < n ? gr.name(p.steps.get(j).edge) : "";
                r.mans.add(mn);
                continue;
            }
            int ci = gr.edgeClass(in.edge), co = gr.edgeClass(out.edge);
            // diğer seçenekler
            int choices = 0;
            double nearest = 999;
            for (int ae : gr.outArcs(v)) {
                int e = ae & 0x7FFFFFFF;
                boolean rv = (ae & RouteGraph.REV) != 0;
                if (e == in.edge) continue;
                if (e == out.edge && rv == out.rev) continue;
                choices++;
                double a2 = norm(gr.bearingFrom(e, rv) - bIn);
                if (Math.abs(a2 - ang) < Math.abs(nearest - ang)) nearest = a2;
            }
            if (choices == 0) continue;                    // seçenek yok: anlatılacak bir şey yok
            double aa = Math.abs(ang);
            mn.right = ang > 0;
            if (ci == 1 && co == 2) {
                mn.type = EXIT;
            } else if (aa < 25) {
                if (Math.abs(nearest) < 45 && Math.abs(nearest - ang) < 60) {
                    mn.type = KEEP;
                    mn.right = ang > nearest;
                } else continue;
            } else if (co == 1 && ci == 2) {
                continue;                                  // otoyola katılma: yönerge gerekmez
            } else if (aa < 50) mn.type = SLIGHT;
            else if (aa < 140) mn.type = TURN;
            else if (aa < 170) mn.type = SHARP;
            else mn.type = UTURN;
            mn.road = gr.name(out.edge);
            // aynı adlı yol kavşakta hafifçe kıvrılıyorsa yönerge gereksiz
            if ((mn.type == SLIGHT || mn.type == KEEP) && !mn.road.isEmpty() && mn.road.equals(gr.name(in.edge)) && ci == co) continue;
            r.mans.add(mn);
        }
        Man arr = new Man();
        arr.type = ARRIVE;
        arr.at = r.length;
        arr.idx = m - 1;
        r.mans.add(arr);
        r.destLat = p.end.lat;
        r.destLon = p.end.lon;
        return r;
    }

    /** Polyline'ı baştan a..b metre arasında kes. */
    private static ArrayList<double[]> cut(double[] la, double[] lo, double a, double b) {
        ArrayList<double[]> o = new ArrayList<>();
        double acc = 0;
        for (int i = 0; i < la.length - 1; i++) {
            double d = dist(la[i], lo[i], la[i + 1], lo[i + 1]);
            double s0 = acc, s1 = acc + d;
            if (s1 >= a && s0 <= b) {
                double t0 = d == 0 ? 0 : Math.max(0, (a - s0) / d), t1 = d == 0 ? 1 : Math.min(1, (b - s0) / d);
                double[] p0 = {la[i] + (la[i + 1] - la[i]) * t0, lo[i] + (lo[i + 1] - lo[i]) * t0};
                double[] p1 = {la[i] + (la[i + 1] - la[i]) * t1, lo[i] + (lo[i + 1] - lo[i]) * t1};
                if (o.isEmpty()) o.add(p0);
                o.add(p1);
            }
            acc = s1;
        }
        if (o.isEmpty()) {
            o.add(new double[]{la[0], lo[0]});
            o.add(new double[]{la[la.length - 1], lo[lo.length - 1]});
        }
        return o;
    }

    /** Kalan süre metni: "7 dk", "1 sa 5 dk". Dakika önce yuvarlanır ("1 sa 60 dk" olmasın). */
    static String durShort(double seconds) {
        long min = Math.max(1, Math.round(seconds / 60));
        if (Lang.en) return min < 60 ? min + " min" : (min / 60) + " h " + (min % 60) + " min";
        return min < 60 ? min + " dk" : (min / 60) + " sa " + (min % 60) + " dk";
    }

    static double norm(double a) {
        a = ((a % 360) + 360) % 360;
        return a > 180 ? a - 360 : a;
    }

    static double dist(double la1, double lo1, double la2, double lo2) {
        double kx = Math.cos(Math.toRadians((la1 + la2) / 2)) * 111320.0;
        double dx = (lo2 - lo1) * kx, dy = (la2 - la1) * 110540.0;
        return Math.sqrt(dx * dx + dy * dy);
    }

    /** "300 metre sonra" / "1,5 kilometre sonra". */
    static String distPhrase(double m) {
        if (m >= 950) return String.format(Locale.GERMANY, "%.1f kilometre sonra", Math.round(m / 100) / 10.0).replace(",0 ", " ");
        long r = m >= 300 ? Math.round(m / 100) * 100 : Math.round(m / 50) * 50;
        return Math.max(50, r) + " metre sonra";
    }

    /** Ekranda kısa mesafe: "300 m", "1,2 km". */
    static String distShort(double m) {
        if (m >= 1000) return String.format(Locale.GERMANY, "%.1f km", m / 1000);
        long r = m >= 100 ? Math.round(m / 10) * 10 : Math.max(0, Math.round(m / 5) * 5);
        return r + " m";
    }
}
