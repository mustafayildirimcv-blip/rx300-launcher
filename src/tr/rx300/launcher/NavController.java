package tr.rx300.launcher;

import android.location.Location;
import android.os.Handler;
import android.os.HandlerThread;
import android.widget.Toast;
import java.io.File;
import java.util.Locale;

/**
 * Ana ekran navigasyonu: rota hesabı (arka planda), sürüş takibi, sesli yönlendirme, yeniden hesaplama.
 * GPS, uygulama genelindeki Drive dinleyicisinden gelir; ana ekran açık olmasa da (radyo, müzik) yönlendirme sürer.
 */
final class NavController implements Drive.Listener {
    interface View {
        void onRoute(RoutePlan p);          // null: rota kapandı

        void onProgress(NavSession s);
    }

    private final MainActivity a;
    private final View view;
    private final HandlerThread th = new HandlerThread("rota");
    private final Handler bg, ui = new Handler(android.os.Looper.getMainLooper());
    private static android.content.Context ctxRef;
    private RouteGraph graph;
    NavSession session;
    private double dLat, dLon;
    private String dName;
    private boolean routing;
    private int routeGeneration;
    private boolean restartRoute;
    private long lastReroute;

    NavController(MainActivity a, View v) {
        this.a = a;
        this.view = v;
        ctxRef = a.getApplicationContext();
        th.start();
        bg = new Handler(th.getLooper());
    }

    static File dataFile(android.content.Context c) {
        File f = DataFiles.find(c, "route.bin");
        return f != null ? f : new File(c.getExternalFilesDir(null), "route.bin");
    }

    /**
     * Rota ağını aç. Önce iç depolamadaki kopya; yoksa /sdcard'daki. /sdcard'da belleğe eşleme başarısız olursa
     * (bazı ünitelerde kart depolaması eşlemeyi desteklemiyor) dosya bir kez iç depolamaya kopyalanıp oradan açılır.
     */
    static RouteGraph openGraph(android.content.Context c) {
        long t0 = Perf.now();
        RouteGraph g = openGraph0(c);
        Perf.mark("rota ağı" + (g == null ? " (açılamadı)" : ""), t0);
        return g;
    }

    private static RouteGraph openGraph0(android.content.Context c) {
        File inner = new File(c.getFilesDir(), "route.bin");
        if (inner.isFile() && inner.length() > 1000) {
            RouteGraph g = RouteGraph.open(inner);
            if (g != null) return g;
        }
        File f = dataFile(c);
        unpack(f);
        RouteGraph g = RouteGraph.open(f);
        if (g != null) return g;
        String first = RouteGraph.lastError;
        if (f.isFile() && f.length() > 1000) {
            File tmp = new File(c.getFilesDir(), "route.tmp");
            try (java.io.InputStream in = new java.io.FileInputStream(f); java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
                byte[] b = new byte[1 << 16];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
            } catch (Throwable t) {
                RxLog.w(t);
                tmp.delete();
                RouteGraph.lastError = first + " / kopya: " + t.getMessage();
                return null;
            }
            if (tmp.renameTo(inner)) {
                g = RouteGraph.open(inner);
                if (g != null) {
                    android.util.Log.i("RX", "rota ağı iç depolamadan açıldı (/sdcard: " + first + ")");
                    return g;
                }
            }
        }
        return null;
    }

    /** route.bin yoksa yanındaki route.bin.gz bir kez açılır (dosya aktarımı küçük olsun diye sıkıştırılmış gelir). */
    static void unpack(File f) {
        File gz = new File(f.getPath() + ".gz");
        if (!gz.isFile() && ctxRef != null) {
            File g = DataFiles.find(ctxRef, "route.bin.gz", "route_munih_v1.bin.gz");
            if (g != null) gz = g;
        }
        if (f.isFile() && (!gz.isFile() || f.lastModified() >= gz.lastModified())) return;
        if (!gz.isFile()) return;
        File tmp = new File(f.getPath() + ".tmp");
        try (java.io.InputStream in = new java.util.zip.GZIPInputStream(new java.io.FileInputStream(gz), 65536);
             java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
        } catch (Throwable t) {
            RxLog.w(t);
            tmp.delete();
            return;
        }
        if (tmp.renameTo(f)) {
            if (gz.getParentFile() != null && gz.getParentFile().equals(f.getParentFile())) gz.delete();
        }
    }

    /** Kısayol süreleri için hesaplanan rotalar ("Eve git" basılınca hazırsa anında kullanılır). */
    private static final class Ready {
        double fromLat, fromLon, toLat, toLon;
        long at;
        RoutePlan plan;
    }

    private final java.util.ArrayList<Ready> ready = new java.util.ArrayList<>();

    private synchronized void keep(Location from, double lat, double lon, RoutePlan pl) {
        for (int i = ready.size() - 1; i >= 0; i--) {
            Ready r = ready.get(i);
            if (dist(r.toLat, r.toLon, lat, lon) < 30) ready.remove(i);
        }
        Ready r = new Ready();
        r.fromLat = from.getLatitude();
        r.fromLon = from.getLongitude();
        r.toLat = lat;
        r.toLon = lon;
        r.at = System.currentTimeMillis();
        r.plan = pl;
        ready.add(r);
        if (ready.size() > 4) ready.remove(0);
    }

    /** Buradan hedefe hazır rota (10 dk içinde, 40 m yakından hesaplanmış); kullanılınca listeden çıkar. */
    private synchronized RoutePlan take(Location here, double lat, double lon) {
        for (int i = 0; i < ready.size(); i++) {
            Ready r = ready.get(i);
            if (dist(r.toLat, r.toLon, lat, lon) < 30 && dist(r.fromLat, r.fromLon, here.getLatitude(), here.getLongitude()) < 40
                    && System.currentTimeMillis() - r.at < 600000) {
                ready.remove(i);
                return r.plan;
            }
        }
        return null;
    }

    private static double dist(double la1, double lo1, double la2, double lo2) {
        float[] o = new float[1];
        Location.distanceBetween(la1, lo1, la2, lo2, o);
        return o[0];
    }

    interface EtaCb {
        void done(double seconds, double meters);   // bulunamazsa -1
    }

    /** Arka planda kısa rota hesabı: kısayollardaki "Eve 25 dk" için. */
    void eta(final Location from, final double lat, final double lon, final EtaCb cb) {
        bg.post(new Runnable() {
            @Override
            public void run() {
                double sec = -1, m = -1;
                try {
                    if (graph == null) graph = openGraph(a);
                    if (graph != null) {
                        RouteGraph.Snap s = graph.snap(from.getLatitude(), from.getLongitude(), Double.NaN, 250);
                        RouteGraph.Path p = graph.routeTo(s, lat, lon, 400);
                        if (p != null) {
                            RoutePlan pl = RoutePlan.build(graph, p);
                            sec = pl.timeS;
                            m = pl.length;
                            keep(from, lat, lon, pl);
                        }
                    }
                } catch (Throwable t) {
                    RxLog.w(t);
                }
                final double fs = sec, fm = m;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        cb.done(fs, fm);
                    }
                });
            }
        });
    }

    /** Hedefe rota başlat. Rota bulunamazsa (veri yok / bölge dışı) false ile geri çağırır. */
    void start(final double lat, final double lon, final String name) {
        ++routeGeneration;
        Speech.get(a).clearNavigation();
        session = null;
        waiting = false;
        dLat = lat;
        dLon = lon;
        dName = name == null ? "Hedef" : name;
        restartRoute = routing;
        if (!routing) compute(true);
    }

    void stop() {
        session = null;
        ++routeGeneration;
        restartRoute = false;
        Speech.get(a).clearNavigation();
        waiting = false;
        Drive.get(a).remove(this);
        view.onRoute(null);
    }

    private void compute(final boolean first) {
        if (routing) return;
        routing = true;
        final int generation = routeGeneration;
        final double lat = dLat, lon = dLon;
        final String destination = dName;
        final Location here = Drive.get(a).loc != null ? Drive.get(a).loc : a.lastLoc;
        bg.post(new Runnable() {
            @Override
            public void run() {
                String err = null;
                RoutePlan plan = null;
                try {
                    if (graph == null) graph = openGraph(a);
                    if (graph == null) {
                        if (graph == null) android.util.Log.e("RX", "rota ağı: " + RouteGraph.lastError);
                        else android.util.Log.i("RX", "rota ağı açıldı: " + graph.N + " düğüm");
                    }
                    if (graph == null) err = "Rota verisi yok: " + RouteGraph.lastError;
                    else if (here == null) err = "Konum bekleniyor";
                    else if (first && (!here.hasSpeed() || here.getSpeed() < 3) && (plan = take(here, lat, lon)) != null) {
                        // dururken: kısayol süresi için az önce hesaplanmış rota hazır
                        android.util.Log.i("RXPERF", "rota hazırdı, hesap yok");
                    } else {
                        double hd = here.hasBearing() && here.hasSpeed() && here.getSpeed() > 3 ? here.getBearing() : Double.NaN;
                        RouteGraph.Snap s = graph.snap(here.getLatitude(), here.getLongitude(), hd, 250);
                        if (s == null && !Double.isNaN(hd)) s = graph.snap(here.getLatitude(), here.getLongitude(), Double.NaN, 250);
                        if (s == null) s = graph.snap(here.getLatitude(), here.getLongitude(), Double.NaN, 1200);
                        RouteGraph.Snap t = graph.snap(lat, lon, Double.NaN, 400);
                        if (t == null) t = graph.snap(lat, lon, Double.NaN, 1200);
                        if (s == null) err = "Konum yakınında yol bulunamadı";
                        else if (t == null) err = "Bölge dışında";
                        else {
                            long t0 = Perf.now();
                            RouteGraph.Path p = graph.route(s, t);
                            if (p == null) p = graph.routeAround(s, t, lat, lon, 400);     // hedefin diğer yönü / yakın kenar (aynı aramayı tekrarlamadan)
                            Perf.mark("rota hesabı (" + (p == null ? "yok" : p.visited + " düğüm") + ")", t0);
                            if (p == null) err = "Rota bulunamadı";
                            else {
                                plan = RoutePlan.build(graph, p);
                                android.util.Log.i("RXROUTE", String.format(java.util.Locale.US,
                                        "from=%.5f,%.5f s=%d[%s,%s,%s] -> to=%.5f,%.5f t=%d[%s] len=%.0fm vis=%d",
                                        here.getLatitude(), here.getLongitude(), s.edge, graph.name(s.edge), s.allowFwd, s.allowBwd,
                                        lat, lon, t.edge, graph.name(t.edge), plan.length, p.visited));
                            }
                        }
                    }
                } catch (Throwable t) {
                    RxLog.w(t);
                    err = "Rota hesaplanamadı";
                }
                final RoutePlan fp = plan;
                final String fe = err;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        routing = false;
                        if (generation != routeGeneration) {
                            if (restartRoute) {
                                restartRoute = false;
                                compute(true);
                            }
                            return;
                        }
                        if (fp == null) {
                            if (first) {
                                if ("Konum bekleniyor".equals(fe)) {
                                    waiting = true;                  // GPS gelince onDrive yeniden dener
                                    Drive.get(a).add(NavController.this);
                                    UfukToast.makeText(a, "Konum bekleniyor — bulununca rota kendiliğinden başlayacak", Toast.LENGTH_LONG).show();
                                    a.voice.speak("Konum bekleniyor");
                                } else {
                                    String why = fe.startsWith("Rota verisi") ? fe
                                            : fe.startsWith("Bölge") ? "Hedef harita bölgesinin dışında (Münih 50 km)." : fe;
                                    UfukToast.makeText(a, why, Toast.LENGTH_LONG).show();
                                    a.voice.speak(fe.startsWith("Rota verisi") ? "Rota verisi açılamadı" : fe);
                                }
                            }
                            return;
                        }
                        waiting = false;
                        fp.destName = destination;
                        session = new NavSession(fp);
                        Drive.get(a).add(NavController.this);
                        view.onRoute(fp);
                        if (first) {
                            a.voice.speakNav(String.format(Locale.GERMANY, "Rota hazır. %s, %d dakika.",
                                    RoutePlan.distShort(fp.length).replace(" km", " kilometre").replace(" m", " metre"),
                                    Math.max(1, Math.round(fp.timeS / 60))));
                        } else a.voice.speakNav("Rota yeniden hesaplandı");
                    }
                });
            }
        });
    }

    private boolean waiting;

    @Override
    public void onDrive(Drive d) {
        if (waiting && session == null && d.loc != null && !routing) {
            waiting = false;
            compute(true);
            return;
        }
        NavSession s = session;
        Location l = d.loc;
        if (s == null || l == null || (a.map != null && a.map.holdTunnelPosition(l))) return;
        NavSession.Update u = s.update(l.getLatitude(), l.getLongitude(), l.hasSpeed() ? l.getSpeed() : 0);
        if (u.speak != null) a.voice.speakNav(u.speak);
        view.onProgress(s);
        if (u.arrived) {
            final int generation = routeGeneration;
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (routeGeneration == generation && session != null && session.arrived) stop();
                }
            }, 20000);
        }
        if (u.reroute && System.currentTimeMillis() - lastReroute > 8000) {
            lastReroute = System.currentTimeMillis();
            compute(false);
        }
    }
}
