package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.SparseArray;

/**
 * Ufuk'un tek yazı ailesi: Inter (değişken, assets/fonts/Inter.ttf, OFL lisansı Inter-OFL.txt).
 * Kalınlıklar değişken eksenle üretilir ve önbellekte tutulur. Dosya okunamazsa Roboto'ya düşer.
 * Sayılar eşit genişlikte (tnum): hız 99 → 100 olurken rakamlar yana kaymaz.
 */
final class UfukFont {
    private static Context app;
    private static final SparseArray<Typeface> cache = new SparseArray<>();
    private static boolean failed;

    private UfukFont() {
    }

    /** MainActivity.onCreate'in başında; görünümler kurulmadan önce. */
    static void init(Context c) {
        if (app == null) app = c.getApplicationContext();
    }

    /** wght 100..900, opsz 14 (metin) .. 32 (büyük rakam). */
    static synchronized Typeface get(int wght, int opsz) {
        int key = wght * 100 + opsz;
        Typeface t = cache.get(key);
        if (t != null) return t;
        if (app != null && !failed) {
            try {
                t = new Typeface.Builder(app.getAssets(), "fonts/Inter.ttf")
                        .setFontVariationSettings("'wght' " + wght + ", 'opsz' " + opsz)
                        .build();
            } catch (Throwable e) {
                RxLog.w(e);
            }
            if (t == null) failed = true;       // bir kez dene; her karede yeniden denenmesin
        }
        if (t == null) {      // yedek: sistem Roboto
            String fam = wght <= 200 ? "sans-serif-thin" : wght <= 300 ? "sans-serif-light"
                    : wght < 500 ? "sans-serif" : "sans-serif-medium";
            t = wght >= 650 ? Typeface.DEFAULT_BOLD : Typeface.create(fam, Typeface.NORMAL);
            return t;          // önbelleğe alma: dosya sonra yüklenebilir
        }
        cache.put(key, t);
        return t;
    }

    static Typeface thin() {
        return get(200, 32);
    }

    static Typeface light() {
        return get(300, 28);
    }

    static Typeface reg() {
        return get(400, 14);
    }

    static Typeface med() {
        return get(500, 14);
    }

    static Typeface semi() {
        return get(600, 14);
    }

    static Typeface bold() {
        return get(700, 14);
    }

    static synchronized boolean isOurs(Typeface t) {
        return t != null && cache.indexOfValue(t) >= 0;
    }

    /** Eşit genişlikte rakamlar. */
    static void tnum(Paint p) {
        if (!"tnum".equals(p.getFontFeatureSettings())) p.setFontFeatureSettings("tnum");
    }
}
