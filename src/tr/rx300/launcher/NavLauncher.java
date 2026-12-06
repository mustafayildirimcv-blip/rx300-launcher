package tr.rx300.launcher;

/** MainActivity'den ayrıldı (davranış aynı). */
final class NavLauncher {
    final MainActivity a;

    NavLauncher(MainActivity a) {
        this.a = a;
    }

    // koordinatlar Places.java dosyasından
    private static final String HOME_LL = Places.HOME_LL;
    private static final String WORK_LL = Places.WORK_LL;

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
        navigateTo(dest, name);
    }

    /** Koordinattan yerleşik çevrimdışı rotayı başlatır. */
    void navigateTo(final String dest, final String name) {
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
}
