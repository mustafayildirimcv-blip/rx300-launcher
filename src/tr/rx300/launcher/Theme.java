package tr.rx300.launcher;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

/**
 * Tasarım 2 ("kokpit") tema değerleri: tek sahne, koyu zemin, üstünde yüzen yarı saydam koyu cam kartlar.
 * Bütün ekranlar renk, köşe ve yazı değerlerini buradan alır; tasarımı değiştirmek için bu dosya yeter.
 *
 * Not: Android 10'da gerçek arka plan bulanıklaştırma yok (API 31+). "Buzlu cam" etkisi
 * yüksek opaklıklı koyu dolgu + ince açık kenar + alt gölge ile veriliyor; harita alttan hafifçe seçilir.
 */
final class Theme {
    private Theme() {
    }

    // ---- zemin
    static final int BG0 = 0xFF0B0E14;          // en derin zemin
    static final int BG1 = 0xFF11151E;          // ikinci katman

    // ---- cam katman
    static final int GLASS = 0xD9141922;        // yüzen kart dolgusu (%85)
    static final int GLASS_PRESSED = 0xE6222A38;
    static final int GLASS_SOFT = 0x99141922;   // hafif (harita üstünde küçük rozetler)
    static final int STROKE = 0x24FFFFFF;       // 1dp açık kenar
    static final int SHADOW = 0x59000000;
    static final int INSET = 0x14FFFFFF;        // kart içindeki bölme / iç kutu

    // ---- yazı (öncelik sırasına göre opaklık)
    static final int TXT1 = 0xFFF5F7FA;         // hız, aktif talimat, ana değerler
    static final int TXT2 = 0xB8E6EAF0;         // ikincil
    static final int TXT3 = 0x80E6EAF0;         // etiket
    static final int OFF = 0x4DE6EAF0;          // pasif

    // ---- vurgu
    static final int ACC = 0xFF3B82F6;
    static final int ACC_SOFT = 0x333B82F6;
    static final int COOL = 0xFF5CB8FF;
    static final int WARM = 0xFFFF8A4C;
    static final int RED = 0xFFDC2626;
    static final int GREEN = 0xFF22C55E;
    static final int AMBER = 0xFFF59E0B;

    /** Kokpit sahnesi: harita gündüz de koyu. false yapılırsa eski gün doğumu / batımı geçişi döner. */
    static final boolean DARK_MAP = true;

    // ---- ölçüler (dp / tasarım birimi)
    static final float R_CARD = 20, R_PILL = 28, R_BTN = 14;
    static final float GAP = 16;

    private static Typeface light, regular, medium, bold;

    static Typeface light() {
        if (light == null) light = Typeface.create("sans-serif-light", Typeface.NORMAL);
        return light;
    }

    static Typeface regular() {
        if (regular == null) regular = Typeface.create("sans-serif", Typeface.NORMAL);
        return regular;
    }

    static Typeface medium() {
        if (medium == null) medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        return medium;
    }

    static Typeface bold() {
        if (bold == null) bold = Typeface.create("sans-serif", Typeface.BOLD);
        return bold;
    }

    /** Sayılar için sabit genişlikli rakamlar (hız, sıcaklık, mesafe titremez). */
    static void tabular(Paint p, boolean on) {
        try {
            p.setFontFeatureSettings(on ? "tnum" : null);
        } catch (Throwable ignored) {
            // eski sistem: yok say
        }
    }

    /** Yüzen cam kart: gölge + dolgu + ince kenar. u = 1 tasarım biriminin piksel karşılığı. */
    static void glass(Canvas c, Paint p, RectF r, float radius, float u, boolean pressed) {
        Paint.Style st = p.getStyle();
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(SHADOW);
        c.drawRoundRect(r.left, r.top + 3 * u, r.right, r.bottom + 4 * u, radius, radius, p);
        p.setColor(pressed ? GLASS_PRESSED : GLASS);
        c.drawRoundRect(r, radius, radius, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, u));
        p.setColor(STROKE);
        float h = Math.max(0.5f, u / 2);
        c.drawRoundRect(r.left + h, r.top + h, r.right - h, r.bottom - h, radius, radius, p);
        p.setStyle(st);
    }

    /** Kart içindeki koyu iç kutu (sıcaklık hapı, fan göstergesi gibi). */
    static void inset(Canvas c, Paint p, RectF r, float radius, int color) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color == 0 ? INSET : color);
        c.drawRoundRect(r, radius, radius, p);
    }

    static int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }
}
