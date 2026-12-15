package tr.rx300.launcher;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * "Ufuk" tasarımı: üstte gökyüzü (yazılar), ortada ufuk çizgisi, altta perspektifli yer (harita).
 * Renkler paletten gelir: gündüz için beş seçenek, gece için tek palet.
 * Mod: otomatik (güneşe göre), hep gündüz, hep gece. Seçimler "rx" tercihlerinde saklanır.
 */
final class Ufuk {
    private Ufuk() {
    }

    static final class Pal {
        final String name;
        final boolean dark;
        final int skyTop, skyBot, ground, road, acc, cool, warm, route, routeHi, txt, dim, faint, line;

        Pal(String name, boolean dark, int skyTop, int skyBot, int ground, int road, int acc, int cool, int warm,
            int route, int routeHi, int txt, int dim, int faint, int line) {
            this.name = name;
            this.dark = dark;
            this.skyTop = skyTop;
            this.skyBot = skyBot;
            this.ground = ground;
            this.road = road;
            this.acc = acc;
            this.cool = cool;
            this.warm = warm;
            this.route = route;
            this.routeHi = routeHi;
            this.txt = txt;
            this.dim = dim;
            this.faint = faint;
            this.line = line;
        }
    }

    static final int RED = 0xFFDC2626, GREEN = 0xFF16A34A;

    /** Gündüz paletleri (açık). */
    static final Pal[] DAY = {
            new Pal("Buz", false, 0xFFD6E5F6, 0xFFF6F9FD, 0xFFECF1F7, 0xFF465C78, 0xFF146EDC, 0xFF2563EB, 0xFFEA6E14,
                    0xFFF07814, 0xFFFFC88C, 0xFF0E1624, 0xFF5A687E, 0xFFA8B4C6, 0xFFD0DAE4),
            new Pal("Kum", false, 0xFFECE2CE, 0xFFFAF6EE, 0xFFF4EEE2, 0xFF78644A, 0xFF966828, 0xFF466E96, 0xFFBE601E,
                    0xFFB05428, 0xFFF0BE8C, 0xFF1C160E, 0xFF6E6250, 0xFFBEB19C, 0xFFE0D6C4),
            new Pal("Adaçayı", false, 0xFFD6E8DE, 0xFFF4FAF6, 0xFFEAF3ED, 0xFF466858, 0xFF108060, 0xFF0E7490, 0xFFD66040,
                    0xFFE25846, 0xFFFFBEAA, 0xFF0E1C16, 0xFF54685E, 0xFFA6BCB2, 0xFFD0E0D6),
            new Pal("Lavanta", false, 0xFFE2DCF6, 0xFFF8F6FD, 0xFFF0EDF9, 0xFF605884, 0xFF6D40D9, 0xFF4F46E5, 0xFFDB2777,
                    0xFFDB2777, 0xFFFAB4D7, 0xFF16122A, 0xFF62597E, 0xFFB4ACCC, 0xFFDCD6EE),
            new Pal("Grafit", false, 0xFFDEE0E4, 0xFFF8F8F9, 0xFFEEEFF1, 0xFF464A52, 0xFF18181B, 0xFF2563EB, 0xFFDC2626,
                    0xFFDC2626, 0xFFFCA5A5, 0xFF111114, 0xFF5E6168, 0xFFB0B3BA, 0xFFD6D8DC),
    };

    /** Gece paleti (tek seçenek): siyah zemin, ışık çizgisi yollar. */
    static final Pal NIGHT = new Pal("Gece", true, 0xFF020408, 0xFF060A12, 0xFF020408, 0xFF78A8CC, 0xFF96D2FF,
            0xFF78BEFF, 0xFFFFAA5A, 0xFFFFB46E, 0xFFFFF0DC, 0xFFECF4FF, 0xFF788CA5, 0xFF3C4A5C, 0xFF1E2834);

    static final int AUTO = 0, DAY_MODE = 1, NIGHT_MODE = 2;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("rx", Context.MODE_PRIVATE);
    }

    /** Bu dalda varsayılan açık: false yapılırsa eski ana ekran gelir. */
    static boolean enabled(Context c) {
        return prefs(c).getBoolean("ufuk", true);
    }

    static int mode(Context c) {
        return prefs(c).getInt("ufuk_mod", AUTO);
    }

    static void setMode(Context c, int m) {
        prefs(c).edit().putInt("ufuk_mod", m).apply();
        version++;
    }

    static int dayIndex(Context c) {
        return Math.max(0, Math.min(DAY.length - 1, prefs(c).getInt("ufuk_gunduz", 0)));
    }

    static void setDay(Context c, int i) {
        prefs(c).edit().putInt("ufuk_gunduz", i).apply();
        version++;
    }

    /** Palet her değiştiğinde artar; harita karoları buna bakıp yeniden çizilir. */
    static volatile int version;

    private static long sunAt;
    private static boolean sunNight;

    /** Şu anki palet: moda ve (otomatikte) güneşe göre. */
    static Pal pal(Context c) {
        int m = mode(c);
        if (m == NIGHT_MODE) return NIGHT;
        if (m == DAY_MODE) return DAY[dayIndex(c)];
        long now = System.currentTimeMillis();
        if (now - sunAt > 60000) {
            sunAt = now;
            double lat = 48.14, lon = 11.58;          // konum yoksa Münih
            android.location.Location l = Drive.get(c).loc;
            if (l != null) {
                lat = l.getLatitude();
                lon = l.getLongitude();
            }
            boolean n = Sun.night(lat, lon, now);
            if (n != sunNight) version++;
            sunNight = n;
        }
        return sunNight ? NIGHT : DAY[dayIndex(c)];
    }

    /** Hızlı düğme: otomatik → gündüz → gece → otomatik. */
    static void cycleMode(Context c) {
        setMode(c, (mode(c) + 1) % 3);
    }

    /** Geri düğmesi (TextView): kalın, belirgin, ince halka çerçeveli "‹  Başlık". */
    static void styleBack(android.widget.TextView t, String title) {
        Pal pl = pal(t.getContext());
        float d = t.getResources().getDisplayMetrics().density;
        t.setText("‹   " + title);
        t.setTextColor(pl.txt);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 23);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        t.setLetterSpacing(0.02f);
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        t.setPadding(Math.round(18 * d), Math.round(9 * d), Math.round(24 * d), Math.round(9 * d));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(alpha(pl.acc, 0x16));
        g.setCornerRadius(28 * d);
        g.setStroke(Math.max(1, Math.round(1.5f * d)), alpha(pl.acc, 0xCC));
        t.setBackground(g);
    }

    static int alpha(int c, int a) {
        return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }

    static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    /** Haritanın bu palete göre çizim renkleri: Konsept A (Architectural Night 2.5D) derinliği ve kontrast hiyerarşisi. */
    static MapRender.Style mapStyle(Pal p) {
        MapRender.Style s = new MapRender.Style();
        int g = p.dark ? 0xFF04070D : p.ground, r = p.road;
        s.land = g;
        s.urban = p.dark ? 0xFF0B121E : mix(g, r, 0.08f);
        s.green = p.dark ? 0xFF0A241B : mix(g, 0xFFB4D6BC, 0.45f);
        s.forest = p.dark ? 0xFF071C15 : mix(g, 0xFFA2C9AC, 0.50f);
        s.water = p.dark ? 0xFF0E3254 : mix(g, 0xFF9AC4E6, 0.55f);
        s.rail = mix(g, r, p.dark ? 0.22f : 0.25f);
        s.casing = p.dark ? 0xFF020408 : g;
        s.minor = mix(g, r, p.dark ? 0.24f : 0.28f);
        s.tertiary = mix(g, r, p.dark ? 0.44f : 0.45f);
        s.secondary = mix(g, r, p.dark ? 0.62f : 0.60f);
        s.primary = mix(g, r, p.dark ? 0.78f : 0.75f);
        s.trunk = mix(g, r, 0.90f);
        s.motorway = r;
        s.text = p.dim;
        s.halo = g;
        return s;
    }
}
