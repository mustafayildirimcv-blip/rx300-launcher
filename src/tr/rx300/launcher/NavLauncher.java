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

    static final String NAVIT = "org.navitproject.navit";

    /** Harita uygulaması olarak Navit mi kullanılıyor? (seçilmişse ya da seçim yokken kuruluysa) */
    private boolean useNavit() {
        boolean navit = a.getPackageManager().getLaunchIntentForPackage(NAVIT) != null;
        String p = a.prefs.getString("navPkg", null);
        // seçilen uygulama gerçekten kuruluysa onu kullan; değilse kurulu olana düş
        if (p != null && a.getPackageManager().getLaunchIntentForPackage(p) != null) return p.equals(NAVIT);
        if (navit) return true;
        return false;
    }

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

    /** Koordinata (lat,lon) rota başlat: Navit varsa Navit, yoksa Organic Maps + AutoStart. */
    void navigateTo(final String dest, final String name, final String addr) {
        if (SpeedActivity.current != null) {
            SpeedActivity.current.finish();
            a.handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    navigateTo(dest, name, addr);
                }
            }, 600);
            return;
        }
        if (a.lastLoc == null) {
            Drive d = Drive.get(a);
            if (d.loc != null) a.lastLoc = d.loc;
        }
        String url;
        try {
            if (dest == null) {
                url = "geo:0,0?q=" + java.net.URLEncoder.encode(addr, "UTF-8").replace("+", "%20");
            } else {
                // Hedefi işaretle; "Rota" ve "Başlat" düğmelerine AutoStart basar.
                // (om://route başlangıç noktasıyla açılınca sadece önizleme olur, navigasyon başlamaz.)
                url = "om://map?v=1&ll=" + dest + "&n=" + java.net.URLEncoder.encode(name, "UTF-8") + "&z=16";
            }
        } catch (Exception e) {
            return;
        }
        boolean navit = useNavit();
        if (navit) url = "google.navigation:q=" + dest; // Navit bu bağlantıyla navigasyonu doğrudan başlatır
        Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
        String pkg = navit ? NAVIT : null;
        if (!navit) for (String k : new String[]{"app.organicmaps.web", "app.organicmaps"}) {
            if (a.getPackageManager().getLaunchIntentForPackage(k) != null) {
                pkg = k;
                break;
            }
        }
        if (pkg != null) i.setPackage(pkg);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        a.lastMapLaunch = System.currentTimeMillis();
        if (!navit) AutoStart.arm();
        try {
            if (freeform() && a.navCard != null && a.navCard.getWidth() > 0) {
                int[] xy = new int[2];
                a.navCard.getLocationOnScreen(xy);
                android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
                o.setLaunchBounds(new android.graphics.Rect(xy[0], xy[1], xy[0] + a.navCard.getWidth(), xy[1] + a.navCard.getHeight()));
                try {
                    android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 5);
                } catch (Throwable ignored) {
                    RxLog.w(ignored);
                }
                a.startActivity(i, o.toBundle());
            } else {
                a.startActivity(i);
            }
        } catch (Throwable t) {
            // ilk tercih açılamadıysa Navit'i dene
            if (!navit && a.getPackageManager().getLaunchIntentForPackage(NAVIT) != null) {
                try {
                    Intent ni = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=" + dest));
                    ni.setPackage(NAVIT);
                    ni.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    a.startActivity(ni);
                    return;
                } catch (Throwable ignored) {
                    RxLog.w(ignored);
                }
            }
            Toast.makeText(a, "Navigasyon uygulaması açılamadı (Navit ya da Organic Maps kurulu mu?)", Toast.LENGTH_LONG).show();
        }
    }

    void openNav() {
        String p = a.prefs.getString("navPkg", null);
        String[] cands = p != null ? new String[]{p} : new String[]{"app.organicmaps", "app.organicmaps.web", "com.mapswithme.maps.pro"};
        for (String k : cands) {
            Intent li = a.getPackageManager().getLaunchIntentForPackage(k);
            if (li != null) {
                li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    a.startActivity(li);
                    return;
                } catch (Exception ignored) {
                    RxLog.w(ignored);
                }
            }
        }
        Toast.makeText(a, "Organic Maps bulunamadı. Değiştirmek için basılı tutun.", Toast.LENGTH_LONG).show();
    }

    void assignNav() {
        final List<ResolveInfo> apps = Apps.load(a);
        final CharSequence[] names = new CharSequence[apps.size()];
        for (int k = 0; k < apps.size(); k++) names[k] = apps.get(k).loadLabel(a.getPackageManager());
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Navigasyon kartına uygulama seç")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        a.prefs.edit().putString("navPkg", apps.get(w).activityInfo.packageName).putString("navName", names[w].toString()).apply();
                        a.recreate();
                    }
                })
                .setNegativeButton("Organic Maps'e dön", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        a.prefs.edit().remove("navPkg").remove("navName").apply();
                        a.recreate();
                    }
                })
                .show();
    }

    final Runnable mapLaunch = new Runnable() {
        @Override
        public void run() {
            embedMap(false);
        }
    };

    boolean freeform() {
        try {
            return android.provider.Settings.Global.getInt(a.getContentResolver(), "enable_freeform_support", 0) == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Haritayı navigasyon kartının tam yerinde serbest pencere olarak açar. */
    void embedMap(boolean userTap) {
        if (a.navCard == null || a.navCard.getWidth() == 0) return;
        Intent li = null;
        String p = a.prefs.getString("navPkg", null);
        String[] cands = p != null ? new String[]{p} : new String[]{NAVIT, "app.organicmaps.web", "app.organicmaps", "com.mapswithme.maps.pro"};
        for (String k : cands) {
            li = a.getPackageManager().getLaunchIntentForPackage(k);
            if (li != null) break;
        }
        if (li == null) {
            if (userTap) openNav();
            return;
        }
        int[] xy = new int[2];
        a.navCard.getLocationOnScreen(xy);
        android.graphics.Rect r = new android.graphics.Rect(xy[0], xy[1], xy[0] + a.navCard.getWidth(), xy[1] + a.navCard.getHeight());
        android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
        o.setLaunchBounds(r);
        try {
            android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 5);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        a.lastMapLaunch = System.currentTimeMillis();
        try {
            a.startActivity(li, o.toBundle());
        } catch (Throwable t) {
            if (userTap) openNav();
        }
    }
}
