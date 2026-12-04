package tr.rx300.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.SystemClock;

import java.util.Locale;

/**
 * Navit'ten gelen "sıradaki dönüş" bilgisi.
 * Yamalı Navit, navit.xml'deki görünmez OSD satırını (RXNAV|kısa talimat|mesafe|sokak) çizmek yerine
 * tr.rx300.NAVIT_TURN yayını olarak gönderir.
 */
final class NavTurn {

    static final String ACTION = "tr.rx300.NAVIT_TURN";

    enum Kind {STRAIGHT, SLIGHT, TURN, SHARP, KEEP, EXIT, UTURN, ROUNDABOUT, DEST}

    static volatile Kind kind = Kind.STRAIGHT;
    static volatile boolean left;
    static volatile String dist = "", street = "", text = "";
    static volatile long at;

    interface Listener {
        void onTurn();
    }

    static volatile Listener listener;
    private static boolean registered;
    private static Context app;
    /** Navit'in son bildirdiği mesafe (m) ve o andaki yolculuk sayacı: arada kendi GPS'imizle geri sayarız. */
    private static double distM = Double.NaN, tripAt;

    static synchronized void init(Context c) {
        if (registered) return;
        registered = true;
        app = c.getApplicationContext();
        c.getApplicationContext().registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent i) {
                String d = i.getStringExtra("d");
                if (d != null) parse(d);
            }
        }, new IntentFilter(ACTION));
    }

    private static double trip() {
        try {
            return app == null ? 0 : Drive.get(app).tripDist;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Son bildirimden beri gidilen yol (m). */
    private static double since() {
        double d = trip() - tripAt;
        return d < 0 ? 0 : d;
    }

    /**
     * Navit arka plandayken Android konumunu seyrek verir; bu yüzden kart, son bilgiden sonra
     * 15 dk boyunca kendi GPS'imizle geri sayarak açık kalır. Dönüş noktası geçilince kapanır.
     */
    static boolean active() {
        if (at == 0 || (dist.isEmpty() && text.isEmpty())) return false;
        long age = SystemClock.elapsedRealtime() - at;
        if (age < 4000) return true;
        if (age > 15 * 60000 || Double.isNaN(distM)) return false;
        return since() < distM + 60;
    }

    /** Ekranda gösterilecek mesafe: son bilgiden kalan yol. */
    static String distText() {
        if (Double.isNaN(distM)) return dist;
        double r = Math.max(0, distM - since());
        if (r >= 1000) return String.format(Locale.US, "%.1f km", r / 1000.0);
        return ((int) Math.round(r / 10.0) * 10) + " m";
    }

    static double meters(String d) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([0-9]+(?:[.,][0-9]+)?)\\s*(km|m)\\b").matcher(d.toLowerCase(Locale.US));
        if (!m.find()) return Double.NaN;
        double v = Double.parseDouble(m.group(1).replace(',', '.'));
        return m.group(2).equals("km") ? v * 1000 : v;
    }

    private static final Locale TR = new Locale("tr", "TR");

    static void parse(String raw) {
        String[] f = raw.split("\\|", -1);
        String t = f.length > 1 ? f[1].trim() : "";
        text = t;
        dist = f.length > 2 ? f[2].trim() : "";
        street = f.length > 3 ? f[3].trim() : "";
        classify(t.toLowerCase(TR));
        distM = meters(dist);
        tripAt = trip();
        at = SystemClock.elapsedRealtime();
        Listener l = listener;
        if (l != null) l.onTurn();
    }

    private static boolean has(String s, String... w) {
        for (String x : w) if (s.contains(x)) return true;
        return false;
    }

    /** Navit'in kısa talimatını (TR / DE / EN) yöne çevirir. */
    static void classify(String s) {
        // "300 m sonra sola dönün, ardından sağa" gibi birleşik talimatlarda sadece ilk manevra
        for (String cut : new String[]{",", " then ", " ardından ", " dann ", " danach "}) {
            int i = s.indexOf(cut);
            if (i > 0) s = s.substring(0, i);
        }
        s = " " + s + " ";
        boolean l = has(s, "left", "sola", " sol", "links", "linke");
        boolean r = has(s, "right", "sağa", " sağ", "rechts");
        left = l && !r;
        if (has(s, "destination", "hedef", "ziel", "varış")) kind = Kind.DEST;
        else if (has(s, "u-turn", "turn around", "yönünü değiştir", "geri dön", "wenden", "kehrtwende")) kind = Kind.UTURN;
        else if (has(s, "roundabout", "kavşağa", "göbek", "kreisverkehr")) kind = Kind.ROUNDABOUT;
        else if (has(s, "exit", "çıkış", "ausfahrt", "leave the motorway", "verlassen")) kind = Kind.EXIT;
        else if (has(s, "keep", "merge", "halten", "einordnen", "devam")) kind = (l || r) ? Kind.KEEP : Kind.STRAIGHT;
        else if (!(l || r)) kind = Kind.STRAIGHT;
        else if (has(s, "sharp", "keskin", "scharf")) kind = Kind.SHARP;
        else if (has(s, "slight", "easily", "kolayca", "hafif", "leicht")) kind = Kind.SLIGHT;
        else kind = Kind.TURN;
        if (kind == Kind.EXIT && !l) left = false; // çıkışlar Avrupa'da sağdan
        if (kind == Kind.UTURN && !r) left = true; // sağdan trafikte U dönüşü soldan
    }
}
