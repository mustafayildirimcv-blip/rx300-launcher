package tr.rx300.launcher;

import android.app.Activity;
import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.util.ArrayList;

/**
 * Uygulama genelinde tek GPS dinleyicisi: hız, yön, yol bilgisi (roads.bin) ve yolculuk istatistikleri.
 * Ana ekran ve hız sayfası aynı veriyi kullanır.
 */
final class Drive {

    interface Listener {
        void onDrive(Drive d);
    }

    private static Drive inst;

    static synchronized Drive get(Context c) {
        if (inst == null) inst = new Drive(c.getApplicationContext());
        return inst;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayList<Listener> listeners = new ArrayList<>();
    private HandlerThread thread;
    private Handler bg;
    private volatile RoadIndex roads;
    private long roadsTry;
    String roadStatus = "";
    private boolean started;

    // anlık
    Location loc;
    double kmh;
    double heading = -1;
    RoadIndex.Result road;
    boolean roadsMissing;

    // yolculuk
    long tripStart, tripLast;
    double tripDist;        // m
    long movingMs;
    double maxKmh;
    private Location prev, prevHeadLoc;

    private Drive(Context c) {
        ctx = c;
    }

    void add(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
        start();
        if (loc != null) l.onDrive(this);
    }

    void remove(Listener l) {
        listeners.remove(l);
    }

    boolean noPermission;
    private long lastGpsFix;
    private long liveGpsFixNs;
    private static final long GPS_FIX_MAX_AGE_NS = 10_000_000_000L;

    boolean hasLiveGps() {
        long age = SystemClock.elapsedRealtimeNanos() - liveGpsFixNs;
        return liveGpsFixNs > 0 && age >= 0 && age < GPS_FIX_MAX_AGE_NS
                && ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    void start() {
        if (started) return;
        noPermission = ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (noPermission) return;
        try {
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            Location last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (last != null && System.currentTimeMillis() - last.getTime() < 10000L && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                noteGpsFix(last);
            }
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, gps, Looper.getMainLooper());
            try {
                lm.registerGnssStatusCallback(new android.location.GnssStatus.Callback() { });
            } catch (Throwable ignored) { }
            started = true;
            // içeride GPS yokken kaba konum (hız yok, sadece yol adı/sınır) — ünitede ağ sağlayıcısı yok, varsa kullan
            boolean net = lm.getAllProviders().contains(LocationManager.NETWORK_PROVIDER);
            if (net) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000, 0, gps, Looper.getMainLooper());
            if (last == null && net) last = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            if (last != null) feed(last);
        } catch (Throwable t) {
            android.util.Log.e("RXYOL", "GPS başlatılamadı", t);
        }
    }

    RoadIndex roads() {
        return roads;
    }

    void setRadar(boolean on) {
        ctx.getSharedPreferences("rx", Context.MODE_PRIVATE).edit().putBoolean("radar", on).apply();
    }

    boolean radarOn() {
        return ctx.getSharedPreferences("rx", Context.MODE_PRIVATE).getBoolean("radar", false);
    }

    /** Ortalama hız (km/sa), sadece hareket halindeki süre üzerinden. */
    int avgKmh() {
        return movingMs < 60000 ? -1 : (int) Math.round(tripDist / (movingMs / 1000.0) * 3.6);
    }

    long tripMs() {
        return tripStart == 0 ? 0 : tripLast - tripStart;
    }

    void resetTrip() {
        tripStart = 0;
        tripDist = 0;
        movingMs = 0;
        maxKmh = 0;
        prev = null;
    }

    private final LocationListener gps = new LocationListener() {
        @Override
        public void onLocationChanged(Location l) {
            if (Demo.running) return;   // tanıtımda emülatörün sabit konumu taklit sürüşü bozmasın
            noteGpsFix(l);
            feed(l);
        }

        @Override
        public void onStatusChanged(String p, int s, Bundle b) {
        }

        @Override
        public void onProviderEnabled(String p) {
        }

        @Override
        public void onProviderDisabled(String p) {
            if (LocationManager.GPS_PROVIDER.equals(p)) liveGpsFixNs = 0;
        }
    };

    private void noteGpsFix(Location location) {
        if (LocationManager.GPS_PROVIDER.equals(location.getProvider())) {
            long fix = location.getElapsedRealtimeNanos();
            if (fix <= SystemClock.elapsedRealtimeNanos()) liveGpsFixNs = Math.max(liveGpsFixNs, fix);
        }
    }

    /** Tanıtım modu: taklit konum (gerçek GPS gibi işlenir). */
    void demoFeed(Location l) {
        noteGpsFix(l);
        feed(l);
    }

    private void feed(final Location l) {
        long now = System.currentTimeMillis();
        boolean isGps = LocationManager.GPS_PROVIDER.equals(l.getProvider());
        if (isGps) lastGpsFix = now;
        else if (now - lastGpsFix < 10000) return;
        final double v = l.hasSpeed() ? l.getSpeed() * 3.6 : 0;

        // --- yön
        double hd = -1;
        if (l.hasBearing() && v > 5) hd = l.getBearing();
        else if (prevHeadLoc != null && prevHeadLoc.distanceTo(l) > 8) hd = prevHeadLoc.bearingTo(l);
        if (hd < 0 && v > 5) hd = heading;
        if (hd >= 0) heading = (hd + 360) % 360;
        if (prevHeadLoc == null || prevHeadLoc.distanceTo(l) > 8) prevHeadLoc = l;

        // --- yolculuk: 20 dk'dan uzun ara = yeni yolculuk
        if (tripStart == 0 || now - tripLast > 20 * 60000L) {
            resetTrip();
            tripStart = now;
        }
        if (prev != null && v > 3 && !Demo.running && (!l.hasAccuracy() || l.getAccuracy() < 40)) {
            double d = prev.distanceTo(l);
            long dt = now - tripLast;
            if (d < 200 && dt < 10000) {
                tripDist += d;
                movingMs += dt;
                TripStats.record(ctx, d, dt, v);
            }
        }
        if (v > maxKmh && v < 260 && !Demo.running && (!l.hasAccuracy() || l.getAccuracy() < 25)) maxKmh = v;
        prev = l;
        tripLast = now;
        loc = l;
        kmh = v;
        for (Listener x : new ArrayList<>(listeners)) x.onDrive(Drive.this);

        // --- yol sorgusu arka planda
        if (thread == null) {
            thread = new HandlerThread("yol");
            thread.start();
            bg = new Handler(thread.getLooper());
        }
        bg.removeCallbacksAndMessages(null);
        final double h = hd < 0 ? -1 : (hd + 360) % 360;
        final boolean cams = radarOn();
        bg.post(new Runnable() {
            @Override
            public void run() {
                loadRoads();
                RoadIndex.Result r = null;
                if (roads != null) {
                    try {
                        r = roads.query(l.getLatitude(), l.getLongitude(), h, v, cams);
                    } catch (Throwable t) {
                        android.util.Log.e("RXYOL", "sorgu", t);
                    }
                }
                if (roads != null && r == null) {
                    roadStatus = "yakında yol yok" + (l.hasAccuracy() ? " (±" + Math.round(l.getAccuracy()) + " m)" : "");
                } else if (roads != null) roadStatus = "";
                final RoadIndex.Result res = r;
                final boolean missing = roads == null && roadStatus.startsWith("yol dosyası");
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        road = res;
                        if (Demo.running && Demo.tunnel && road != null) road.tunnel = true;   // tanıtım: tünel taklidi
                        roadsMissing = missing;
                        for (Listener x : new ArrayList<>(listeners)) x.onDrive(Drive.this);
                    }
                });
            }
        });
    }

    static void askLocation(Activity a) {
        if (a.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION}, 77);
        }
    }

    /** Arka plan iş parçacığında çağrılır. 20 sn'de bir yeniden dener. */
    private void loadRoads() {
        if (roads != null || System.currentTimeMillis() - roadsTry < 20000) return;
        roadsTry = System.currentTimeMillis();
        File any = DataFiles.findCached(ctx, "roads.bin", "roads.bin");
        File[] cands = {
                any != null ? any : new File(ctx.getExternalFilesDir(null), "roads.bin"),
                new File("/sdcard/roads.bin"),
                new File("/sdcard/Download/roads.bin"),
                new File("/storage/emulated/0/Download/roads.bin")};
        for (File f : cands) {
            try {
                if (f.exists() && f.canRead() && f.length() > 1000) {
                    roads = new RoadIndex(f);
                    roadStatus = "";
                    return;
                }
            } catch (Throwable t) {
                android.util.Log.e("RXYOL", "yol dosyası açılamadı: " + f, t);
            }
        }
        roadStatus = "yol dosyası yok";
    }

    File roadsTarget() {
        return new File(ctx.getExternalFilesDir(null), "roads.bin");
    }

    /** Seçilen dosyayı uygulamanın klasörüne kopyalar. Arka planda çağır. */
    boolean importRoads(android.net.Uri u) {
        try {
            File tmp = new File(ctx.getExternalFilesDir(null), "roads.tmp");
            try (java.io.InputStream in = ctx.getContentResolver().openInputStream(u);
                 java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
                if (in == null) return false;
                byte[] b = new byte[1 << 16];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
            }
            new RoadIndex(tmp); // biçim kontrolü
            File dst = roadsTarget();
            dst.delete();
            if (!tmp.renameTo(dst)) return false;
            roads = null;
            roadsTry = 0;
            bgPost(new Runnable() {
                @Override
                public void run() {
                    loadRoads();
                }
            });
            return true;
        } catch (Throwable t) {
            android.util.Log.e("RXYOL", "içe aktarma", t);
            return false;
        }
    }

    private void bgPost(Runnable r) {
        if (thread == null) {
            thread = new HandlerThread("yol");
            thread.start();
            bg = new Handler(thread.getLooper());
        }
        bg.post(r);
    }

    static String compass(double h) {
        if (h < 0) return "";
        String[] n = {"KUZEY", "KUZEYDOĞU", "DOĞU", "GÜNEYDOĞU", "GÜNEY", "GÜNEYBATI", "BATI", "KUZEYBATI"};
        return n[(int) Math.round(h / 45.0) % 8];
    }
}
