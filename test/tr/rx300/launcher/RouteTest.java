package tr.rx300.launcher;

/** İnternetsiz rota motoru (route.bin): gerçek Münih rotaları, manevralar, sürüş benzetimi. */
final class RouteTest {
    static RouteGraph gr;

    static RoutePlan plan(double la1, double lo1, double la2, double lo2) {
        RouteGraph.Snap s = gr.snap(la1, lo1, Double.NaN, 300), t = gr.snap(la2, lo2, Double.NaN, 300);
        RouteGraph.Path p = gr.route(s, t);
        return p == null ? null : RoutePlan.build(gr, p);
    }

    static void run() throws Exception {
        Check.eq("süre: 7 dk", RoutePlan.durShort(7 * 60), "7 dk");
        Check.eq("süre: 59,7 dk -> 1 sa 0 dk", RoutePlan.durShort(3582), "1 sa 0 dk");
        Check.eq("süre: 1 sa 60 dk olmaz", RoutePlan.durShort(7190), "2 sa 0 dk");
        Check.eq("süre: 1 sa 5 dk", RoutePlan.durShort(3900), "1 sa 5 dk");
        Check.eq("süre: en az 1 dk", RoutePlan.durShort(10), "1 dk");

        java.io.File f = new java.io.File(System.getenv("RX_ROUTE") != null ? System.getenv("RX_ROUTE") : "/home/claude/mapwork/route.bin");
        gr = RouteGraph.open(f);
        if (gr == null) { Check.skip("rota: route.bin yok"); return; }
        Check.ok("rota: ağ yüklendi (" + gr.N + " düğüm)", gr.N > 100000);
        // hedef tek yönlü bir kenara oturuyor ve oraya o yönden girilemiyor: diğer kenar denenmeli
        RouteGraph.Snap so = gr.snap(48.17310, 11.54660, Double.NaN, 300);
        Check.ok("rota: Olympiapark -> Bayerstraße 6 (ilk deneme başarısız, yedek kenar)", gr.route(so, gr.snap(48.139488, 11.56256, Double.NaN, 400)) == null);
        Check.ok("rota: Olympiapark -> Bayerstraße 6 yedekle bulunur", gr.routeTo(so, 48.139488, 11.56256, 400) != null);

        Check.eq("mesafe ifadesi 300", RoutePlan.distPhrase(310), "300 metre sonra");
        Check.eq("mesafe ifadesi 1,5 km", RoutePlan.distPhrase(1480), "1,5 kilometre sonra");
        Check.eq("mesafe ifadesi 2 km", RoutePlan.distPhrase(2010), "2 kilometre sonra");

        Object[][] cases = {
                {"Marienplatz → Allianz Arena", 48.1374, 11.5755, 48.2188, 11.6247},
                {"Hauptbahnhof → Flughafen", 48.1402, 11.5600, 48.3538, 11.7861},
                {"Marienplatz → Schloss Dachau", 48.1374, 11.5755, 48.2566, 11.4339},
                {"Sendlinger Tor → Ostbahnhof", 48.1340, 11.5670, 48.1275, 11.6045},
        };
        for (Object[] c : cases) {
            String nm = (String) c[0];
            double a = (Double) c[1], b = (Double) c[2], x = (Double) c[3], y = (Double) c[4];
            long t0 = System.nanoTime();
            RoutePlan p = plan(a, b, x, y);
            long ms = (System.nanoTime() - t0) / 1000000;
            if (p == null) { Check.ok("rota: " + nm + " bulundu", false); continue; }
            double air = RoutePlan.dist(a, b, x, y);
            System.out.println(String.format("   %s: %.1f km, %d dk, %d manevra, %d ms", nm, p.length / 1000, Math.round(p.timeS / 60), p.mans.size(), ms));
            Check.ok(String.format("rota: %s %.1f km (kuş uçuşu %.1f), %d dk, %d manevra, %d ms", nm, p.length / 1000, air / 1000, Math.round(p.timeS / 60), p.mans.size(), ms),
                    p.length > air && p.length < air * 1.9 && p.timeS > air / 33 && p.timeS < air / 5);
        }
        // manevra listesi (göz kontrolü)
        RoutePlan p = plan(48.1340, 11.5670, 48.1275, 11.6045);
        StringBuilder sb = new StringBuilder();
        for (RoutePlan.Man m : p.mans) sb.append(String.format("%n      %5.0f m  %s%s", m.at, m.verb(), m.road.isEmpty() ? "" : " → " + m.road));
        System.out.println("   Sendlinger Tor → Ostbahnhof:" + sb);
        Check.ok("rota: son manevra varış", p.mans.get(p.mans.size() - 1).type == RoutePlan.ARRIVE);

        // sürüş benzetimi: rota üzerinde 12 m/sn
        NavSession ns = new NavSession(p);
        int spoken = 0, reroutes = 0;
        boolean arrived = false;
        StringBuilder said = new StringBuilder();
        for (double s = 0; s <= p.length + 20 && !arrived; s += 12) {
            int i = Math.min(p.indexAt(s), p.lat.length - 2);
            double seg = p.cum[i + 1] - p.cum[i], tt = seg <= 0 ? 0 : Math.min(1, (s - p.cum[i]) / seg);
            NavSession.Update u = ns.update(p.lat[i] + (p.lat[i + 1] - p.lat[i]) * tt + 0.00002, p.lon[i] + (p.lon[i + 1] - p.lon[i]) * tt, 12);
            if (u.speak != null) { spoken++; if (spoken <= 6) said.append("\n      «").append(u.speak).append("»"); }
            if (u.reroute) reroutes++;
            arrived |= u.arrived;
        }
        System.out.println("   ilk sesli uyarılar:" + said);
        Check.ok("navigasyon: rota boyunca yoldan çıkma yok", reroutes == 0);
        Check.ok("navigasyon: varış algılandı", arrived);
        Check.ok("navigasyon: sesli uyarılar (" + spoken + ")", spoken >= p.mans.size());

        // yoldan çıkma: rotadan 150 m uzakta 4 sn
        NavSession n2 = new NavSession(p);
        n2.update(p.lat[0], p.lon[0], 10);
        boolean rr = false;
        for (int k = 0; k < 4; k++) rr |= n2.update(p.lat[0] + 0.0014, p.lon[0], 10).reroute;
        Check.ok("navigasyon: rotadan çıkınca yeniden hesaplama", rr);

        // yön bilgisiyle oturtma: rota üzerindeki bir noktada, gidiş yönüyle
        int mid = p.lat.length / 2;
        double brg = Math.toDegrees(Math.atan2((p.lon[mid + 1] - p.lon[mid]) * Math.cos(Math.toRadians(p.lat[mid])), p.lat[mid + 1] - p.lat[mid]));
        RouteGraph.Snap sn = gr.snap((p.lat[mid] + p.lat[mid + 1]) / 2, (p.lon[mid] + p.lon[mid + 1]) / 2, brg, 50);
        Check.ok("oturtma: gidiş yönünde, geri dönüş önerilmez", sn != null && sn.dist < 5 && !(sn.allowBwd && sn.allowFwd));
    }
}
