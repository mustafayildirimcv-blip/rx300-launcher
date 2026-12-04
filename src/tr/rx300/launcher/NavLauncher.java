package tr.rx300.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.UiModeManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** MainActivity'den ayrıldı (davranış aynı). */
final class NavLauncher {
    final MainActivity a;

    NavLauncher(MainActivity a) {
        this.a = a;
    }

    private static final String HOME_ADDR = Places.HOME_ADDR;
    private static final String WORK_ADDR = Places.WORK_ADDR;

    // koordinatlar Places.java dosyasından
    private static final String HOME_LL = Places.HOME_LL;
    private static final String WORK_LL = Places.WORK_LL;

    /** Organic Maps paketleri (tercih sırasıyla). */
    static final String[] OM = {"app.organicmaps.web", "app.organicmaps", "com.mapswithme.maps.pro"};

    void goTo(final String key) {
        if (SpeedActivity.current != null) {
            // hız sayfası açıksa önce kapat, yoksa harita penceresi onun üstüne biner
            SpeedActivity.current.finish();
            a.handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    goTo(key);
                }
            }, 600);
            return;
        }
        String name = key.equals("ev") ? "Ev" : "İş";
        String dest = a.prefs.getString("place_" + key, key.equals("ev") ? HOME_LL : WORK_LL);
        navigateTo(dest, name, key.equals("ev") ? HOME_ADDR : WORK_ADDR);
    }

    /**
     * Hedefe git: ana ekran navigasyonu (route.bin). Rota verisi yoksa ya da hedef bölge dışındaysa Organic Maps.
     */
    void navigateTo(final String dest, final String name, final String addr) {
        if (dest != null && a.navCtl != null) {
            try {
                String[] ll = dest.split(",");
                final double la = Double.parseDouble(ll[0].trim()), lo = Double.parseDouble(ll[1].trim());
                if (SpeedActivity.current != null) SpeedActivity.current.finish();
                a.navCtl.start(la, lo, name, new Runnable() {
                    @Override
                    public void run() {
                        openOm(dest, name, addr);
                    }
                });
                return;
            } catch (Throwable t) {
                RxLog.w(t);
            }
        }
        openOm(dest, name, addr);
    }

    /** Koordinata (lat,lon) Organic Maps ile rota: AutoStart "Rota" ve "Başlat"a basar. */
    void openOm(final String dest, final String name, final String addr) {
        if (SpeedActivity.current != null) {
            SpeedActivity.current.finish();
            a.handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    openOm(dest, name, addr);
                }
            }, 600);
            return;
        }
        if (a.lastLoc == null) {
            Drive d = Drive.get(a);
            if (d.loc != null) a.lastLoc = d.loc;
        }
        if (dest != null && a.map != null) {
            try {
                String[] ll = dest.split(",");
                a.map.setDest(Double.parseDouble(ll[0].trim()), Double.parseDouble(ll[1].trim()), name);
            } catch (Throwable ignored) {
                RxLog.w(ignored);
            }
        }
        String url;
        try {
            if (dest == null) {
                url = "geo:0,0?q=" + java.net.URLEncoder.encode(addr, "UTF-8").replace("+", "%20");
            } else {
                // Hedefi işaretle; AutoStart önce "Rota/Route to" (bulunduğun yerden), sonra "Başlat"a basar.
                // (om://route başlangıç noktasıyla açılınca özel nokta sayılır: "only available from current location")
                url = "om://map?v=1&ll=" + dest + "&n=" + java.net.URLEncoder.encode(name, "UTF-8") + "&z=16";
            }
        } catch (Exception e) {
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
        for (String k : OM) {
            if (a.getPackageManager().getLaunchIntentForPackage(k) != null) {
                i.setPackage(k);
                break;
            }
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        AutoStart.arm();
        try {
            // Organic Maps artık kutuda değil: navigasyon her zaman tam ekran
            a.startActivity(i, Apps.fullscreen());
        } catch (Throwable t) {
            RxLog.w(t);
            Toast.makeText(a, "Organic Maps açılamadı (kurulu ve etkin mi?)", Toast.LENGTH_LONG).show();
        }
    }

    /** Organic Maps'i tam ekran açar (haritadaki köşe düğmesi). */
    void openNav() {
        for (String k : OM) {
            Intent li = a.getPackageManager().getLaunchIntentForPackage(k);
            if (li != null) {
                li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    a.startActivity(li, Apps.fullscreen());
                    return;
                } catch (Exception ignored) {
                    RxLog.w(ignored);
                }
            }
        }
        Toast.makeText(a, "Organic Maps bulunamadı.", Toast.LENGTH_LONG).show();
    }
}
