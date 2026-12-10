package tr.rx300.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * GPS durumu: görünen ve kullanılan uydular, sinyal gücü, doğruluk, ilk konum süresi.
 * Sayfa açıkken kendi GPS dinleyicisini kaydeder, kapanınca bırakır. Uygulamalar ekranından açılır.
 */
public class GpsActivity extends Activity {
    private LocationManager lm;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final GpsArt art = new GpsArt();
    private final GpsArt.Info info = new GpsArt.Info();
    private java.util.List<GpsArt.Sat> sats = new java.util.ArrayList<>();
    private Location last;
    private long lastAt;
    private View view;

    private final GnssStatus.Callback gnss = new GnssStatus.Callback() {
        @Override
        public void onSatelliteStatusChanged(GnssStatus s) {
            java.util.ArrayList<GpsArt.Sat> l = new java.util.ArrayList<>();
            for (int i = 0; i < s.getSatelliteCount(); i++) {
                GpsArt.Sat x = new GpsArt.Sat();
                x.svid = s.getSvid(i);
                x.type = s.getConstellationType(i);
                x.cn0 = s.getCn0DbHz(i);
                x.el = s.getElevationDegrees(i);
                x.az = s.getAzimuthDegrees(i);
                x.used = s.usedInFix(i);
                l.add(x);
            }
            sats = l;
            view.invalidate();
        }

        @Override
        public void onFirstFix(int ttffMillis) {
            info.ttffMs = ttffMillis;
            view.invalidate();
        }

        @Override
        public void onStopped() {
            sats = new java.util.ArrayList<>();
            view.invalidate();
        }
    };

    private final LocationListener loc = new LocationListener() {
        @Override
        public void onLocationChanged(Location l) {
            last = l;
            lastAt = SystemClock.elapsedRealtime();
            view.invalidate();
        }

        @Override
        public void onStatusChanged(String p, int s, Bundle b) {
        }

        @Override
        public void onProviderEnabled(String p) {
            view.invalidate();
        }

        @Override
        public void onProviderDisabled(String p) {
            view.invalidate();
        }
    };

    /** $GxGSA cümlesinden HDOP (doğruluk çarpanı). */
    private final android.location.OnNmeaMessageListener nmea = new android.location.OnNmeaMessageListener() {
        @Override
        public void onNmeaMessage(String m, long ts) {
            if (m == null || m.length() < 7 || !m.startsWith("GSA", 3)) return;
            String[] f = m.split("[,*]");
            if (f.length > 16) {
                try {
                    info.hdop = Float.parseFloat(f[16]);
                } catch (NumberFormatException ignored) {
                    // boş alan
                }
            }
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            view.invalidate();
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.apply(this);
        getWindow().setStatusBarColor(0xFF0E1116);
        getWindow().setNavigationBarColor(0xFF0E1116);
        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        view = new View(this) {
            @Override
            protected void onDraw(Canvas c) {
                fill();
                art.draw(c, getWidth(), getHeight(), sats, info);
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                // sol üstteki "‹ GPS durumu" başlığına dokununca kapanır
                if (e.getAction() == MotionEvent.ACTION_UP && e.getY() < getHeight() * 0.12f && e.getX() < getWidth() * 0.4f) finish();
                return true;
            }
        };
        setContentView(LeftBar.wrap(this, view, -1));
    }

    private void fill() {
        boolean on = false;
        try {
            on = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        info.gpsOff = !on;
        Location l = last;
        info.fix = l != null;
        info.fixAgeMs = l == null ? -1 : SystemClock.elapsedRealtime() - lastAt;
        info.acc = l != null && l.hasAccuracy() ? l.getAccuracy() : -1;
        info.speedKmh = l != null && l.hasSpeed() ? l.getSpeed() * 3.6f : -1;
        info.alt = l != null && l.hasAltitude() ? (float) l.getAltitude() : Float.NaN;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION}, 5);
            return;
        }
        try {
            lm.registerGnssStatusCallback(gnss, h);
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, loc, Looper.getMainLooper());
            lm.addNmeaListener(nmea, h);
            Location l = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (l != null && SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos() < 5_000_000_000L) {
                last = l;
                lastAt = SystemClock.elapsedRealtime() - (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1_000_000L;
            }
        } catch (Throwable t) {
            RxLog.w(t);
        }
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
        try {
            lm.unregisterGnssStatusCallback(gnss);
            lm.removeUpdates(loc);
            lm.removeNmeaListener(nmea);
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == 5 && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) onResume();
    }
}
