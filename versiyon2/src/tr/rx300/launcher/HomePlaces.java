package tr.rx300.launcher;

import android.content.Intent;
import android.widget.Toast;

/** Ev/iş konumlarını kaydetme (panodan ya da gelen intent'ten) ve Nereye? ekranından gelen hedef. */
final class HomePlaces {
    private final MainActivity a;

    HomePlaces(MainActivity a) {
        this.a = a;
    }

    private static final java.util.regex.Pattern COORD = java.util.regex.Pattern.compile("(-?\\d{1,2}\\.\\d{3,})\\s*[,; ]\\s*(-?\\d{1,3}\\.\\d{3,})");

    static String parseCoord(CharSequence cs) {
        if (cs == null) return null;
        java.util.regex.Matcher m = COORD.matcher(cs);
        if (!m.find()) return null;
        double la = Double.parseDouble(m.group(1)), lo = Double.parseDouble(m.group(2));
        if (Math.abs(la) > 90 || Math.abs(lo) > 180) return null;
        return m.group(1) + "," + m.group(2);
    }

    /** Kayıtlı ev/iş koordinatı ("lat,lon"). */
    String get(String key) {
        return a.prefs.getString("place_" + key, key.equals("ev") ? Places.HOME_LL : Places.WORK_LL);
    }

    void handleExtras(Intent i) {
        if (i == null) return;
        // Nereye? ekranından gelen hedef
        final String ll = i.getStringExtra("nav_ll");
        final String key = i.getStringExtra("nav_key");
        if (ll != null || key != null) {
            final String nm = i.getStringExtra("nav_name");
            i.removeExtra("nav_ll");
            i.removeExtra("nav_key");
            a.handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (key != null) a.nav.goTo(key);
                    else a.nav.navigateTo(ll, nm == null ? "Hedef" : nm, nm == null ? ll : nm);
                }
            }, 400);
        }
        for (String k : new String[]{"ev", "is"}) {
            String v = parseCoord(i.getStringExtra(k));
            if (v != null) {
                a.prefs.edit().putString("place_" + k, v).apply();
                Toast.makeText(a, (k.equals("ev") ? "Ev" : "İş") + " kaydedildi: " + v, Toast.LENGTH_LONG).show();
            }
        }
    }

    void saveFromClipboard(String key) {
        String name = key.equals("ev") ? "Ev" : "İş";
        CharSequence cs = null;
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(MainActivity.CLIPBOARD_SERVICE);
            if (cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) cs = cm.getPrimaryClip().getItemAt(0).coerceToText(a);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        String v = parseCoord(cs);
        if (v == null) {
            Toast.makeText(a, "Panoda koordinat yok. Organic Maps'te " + name + " yer iminin koordinatına dokunup kopyala, sonra bu düğmeyi basılı tut.", Toast.LENGTH_LONG).show();
            return;
        }
        a.prefs.edit().putString("place_" + key, v).apply();
        Toast.makeText(a, name + " kaydedildi: " + v, Toast.LENGTH_LONG).show();
    }
}
