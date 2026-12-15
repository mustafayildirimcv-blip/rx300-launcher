package tr.rx300.launcher;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * Ufuk sayfalarının ortak çizimi: gökyüzü, ufuk parıltısı, perspektif ızgara zemin, yazı.
 * Gölgelendiriciler boyut ve palet değişmedikçe yeniden kurulmaz (kare başına nesne yok).
 * Bütün koordinatlar piksel; çağıran 1280×720 tasarımına göre u ile ölçekler.
 */
final class UfukArt {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        UfukFont.tnum(p);
    }
    final Typeface thin = UfukFont.thin();
    final Typeface light = UfukFont.light();
    final Typeface reg = UfukFont.reg();
    final Typeface med = UfukFont.med();
    private Shader sky, glow, fade;
    private int key;
    private float fadeH;
    private int fadeG, fadeHt;
    Ufuk.Pal pal;

    /** Palet ve gölgelendiricileri hazırlar; glowCol 0 ise paletin vurgusu. */
    void prepare(android.content.Context ctx, int w, int h, float hz, int glowCol) {
        Ufuk.Pal pl = Ufuk.pal(ctx);
        int k = (pl.skyTop * 31) ^ (w * 7) ^ (h * 13) ^ Float.floatToIntBits(hz) ^ glowCol ^ (pl.dark ? 1 : 2);
        if (pl == pal && k == key && sky != null) return;
        pal = pl;
        key = k;
        sky = new LinearGradient(0, 0, 0, hz, pl.skyTop, pl.skyBot, Shader.TileMode.CLAMP);
        int g = glowCol != 0 ? glowCol : (pl.dark ? 0xFF50AAFF : 0xFFFFFFFF);
        int ga = pl.dark ? 0x60 : (glowCol != 0 ? 0x50 : 0xCC);
        glow = new RadialGradient(w / 2f, hz, w * 0.42f, new int[]{Ufuk.alpha(g, ga), Ufuk.alpha(g, 0)}, null, Shader.TileMode.CLAMP);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(1f, 0.12f, w / 2f, hz);
        glow.setLocalMatrix(m);
        fade = null;
    }

    /** Zemin rengi (ufkun altı — Konsept A derin obsidyen / gündüz zemin). */
    int ground() {
        return pal.dark ? 0xFF04070D : pal.skyBot;
    }

    /** Alt kenar sis geçişi (izgara/şerit çizgilerini alttaki kontrollerden pürüzsüzce ayırır). */
    void bottomFade(Canvas c, int w, int h, float height) {
        int g = ground();
        if (fade == null || Math.abs(height - fadeH) > 1f || g != fadeG || h != fadeHt) {   // gece/gündüz değişince de yenile
            fadeH = height;
            fadeG = g;
            fadeHt = h;
            fade = new LinearGradient(0, h - height, 0, h,
                    new int[]{Ufuk.alpha(g, 0), Ufuk.alpha(g, 0xC8), Ufuk.alpha(g, 0xF8)},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        }
        p.setStyle(Paint.Style.FILL);
        p.setShader(fade);
        c.drawRect(0, h - height, w, h, p);
        p.setShader(null);
    }

    void sky(Canvas c, int w, int h, float hz) {
        c.drawColor(ground());
        p.setStyle(Paint.Style.FILL);
        p.setShader(sky);
        c.drawRect(0, 0, w, hz, p);
        p.setShader(glow);
        c.drawRect(0, hz - w * 0.06f, w, hz + w * 0.06f, p);
        p.setShader(null);
        p.setColor(Ufuk.alpha(pal.acc, 0x88));
        c.drawRect(0, hz - 0.5f, w, hz + 0.5f, p);
    }

    /** Ufka doğru daralan çizgiler ve sıklaşan yatay çizgiler. */
    void grid(Canvas c, int w, int h, float hz, int col) {
        float vx = w / 2f, span = w * 0.11f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1);
        p.setShader(null);
        p.setColor(Ufuk.mix(ground(), col, pal.dark ? 0.25f : 0.22f));
        for (int i = -14; i <= 14; i++) c.drawLine(vx + i * w * 0.0047f, hz, vx + i * span, h, p);
        for (int k = 1; k <= 15; k++) {
            float t = k / 15f;
            float y = hz + (h - hz) * (float) Math.pow(t, 2.2);
            p.setColor(Ufuk.mix(ground(), col, (pal.dark ? 0.10f : 0.08f) + 0.22f * t));
            c.drawLine(0, y, w, y, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    void text(Canvas c, String s, float x, float y, float size, Typeface tf, int col, Paint.Align al) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setTypeface(tf);
        p.setTextSize(size);
        p.setColor(col);
        p.setTextAlign(al);
        c.drawText(s, x, y, p);
    }

    float width(String s, float size, Typeface tf) {
        p.setTypeface(tf);
        p.setTextSize(size);
        return p.measureText(s);
    }

    String fit(String s, float max, float size, Typeface tf) {
        if (s == null) return "";
        if (width(s, size, tf) <= max) return s;
        // tek ölçümle kes (eskiden harf harf ölçülüyordu: uzun adda kare başına onlarca measureText)
        int n = p.breakText(s, true, Math.max(0, max - p.measureText("…")), null);
        return s.substring(0, Math.max(1, n)).trim() + "…";
    }

    void stroke(int col, float w) {
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(col);
    }

    /** "‹  Başlık" (sol üst, dokununca geri). */
    void back(Canvas c, String title, float u) {
        float cx = 70 * u, cy = 48 * u, r = 27 * u;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ufuk.alpha(pal.acc, 0x1C));
        c.drawCircle(cx, cy, r, p);
        stroke(Ufuk.alpha(pal.acc, 0xDD), 1.6f * u);
        c.drawCircle(cx, cy, r, p);
        stroke(pal.txt, 3.2f * u);
        c.drawLine(cx + 4 * u, cy - 11 * u, cx - 7 * u, cy, p);
        c.drawLine(cx - 7 * u, cy, cx + 4 * u, cy + 11 * u, p);
        p.setStyle(Paint.Style.FILL);
        text(c, title, 112 * u, 57 * u, 26 * u, med, pal.txt, Paint.Align.LEFT);
    }
}
