package tr.rx300.launcher;

import android.content.Intent;
import android.widget.Toast;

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

    /** Hedefe git: her zaman ana ekran navigasyonu (route.bin); Organic Maps'e kendiliğinden geçilmez. */
    void navigateTo(final String dest, final String name, final String addr) {
        if (dest != null && a.navCtl != null) {
            try {
                String[] ll = dest.split(",");
                final double la = Double.parseDouble(ll[0].trim()), lo = Double.parseDouble(ll[1].trim());
                if (SpeedActivity.current != null) SpeedActivity.current.finish();
                a.navCtl.start(la, lo, name);
                return;
            } catch (Throwable t) {
                RxLog.w(t);
            }
        }
        android.widget.Toast.makeText(a, "Hedef konumu okunamadı", android.widget.Toast.LENGTH_SHORT).show();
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
