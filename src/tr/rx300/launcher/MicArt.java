package tr.rx300.launcher;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * Sesli komut penceresinin çizimi: koyu cam kart, sesle nefes alan renkli küre, altında söylenen söz.
 * mode: 0 dinliyor, 1 anlaşıldı (yeşil ✓), 2 anlaşılmadı (kırmızı ✕), 3 hazırlanıyor.
 */
final class MicArt {
    /** Kartın tasarım boyutu (dp). */
    static final int W = 520, H = 300;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();
    private final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private float lv;

    void draw(Canvas c, float w, float h, int mode, float level, String label, String hint, long t) {
        float d = w / W;
        lv += (Math.min(1f, Math.max(0f, level)) - lv) * 0.3f;
        float sec = t / 1000f;

        // kart
        r.set(2 * d, 2 * d, w - 2 * d, h - 2 * d);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xF00C0F16);
        c.drawRoundRect(r, 34 * d, 34 * d, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * d);
        p.setColor(0x26FFFFFF);
        c.drawRoundRect(r, 34 * d, 34 * d, p);
        p.setStyle(Paint.Style.FILL);

        float cx = w / 2f, cy = 112 * d;
        float R = 62 * d;
        if (mode == 1 || mode == 2) {
            int col = mode == 1 ? 0xFF34D399 : 0xFFF87171;
            p.setShader(new RadialGradient(cx, cy, R * 1.6f, (col & 0x00FFFFFF) | 0x55000000, col & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R * 1.6f, p);
            p.setShader(new RadialGradient(cx - R * 0.3f, cy - R * 0.3f, R * 1.3f, lighten(col), col, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(7 * d);
            p.setColor(0xFFFFFFFF);
            path.reset();
            if (mode == 1) {
                path.moveTo(cx - 24 * d, cy + 2 * d);
                path.lineTo(cx - 7 * d, cy + 19 * d);
                path.lineTo(cx + 26 * d, cy - 17 * d);
            } else {
                float k = 19 * d;
                path.moveTo(cx - k, cy - k);
                path.lineTo(cx + k, cy + k);
                path.moveTo(cx + k, cy - k);
                path.lineTo(cx - k, cy + k);
            }
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        } else {
            boolean wait = mode == 3;
            float amp = wait ? 0.15f : 0.25f + lv;
            // dış hale
            p.setShader(new RadialGradient(cx, cy, R * (1.55f + 0.25f * lv), 0x553B82F6, 0x003B82F6, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R * (1.55f + 0.25f * lv), p);
            // üç renkli damla, sesle açılır
            int[] cols = {0xFF3B82F6, 0xFFA855F7, 0xFF22D3EE};
            float[] sp = {1.3f, 1.7f, 2.3f};
            for (int i = 0; i < 3; i++) {
                double a = sec * sp[i] + i * 2.1;
                float ox = (float) Math.cos(a) * R * 0.28f * amp, oy = (float) Math.sin(a * 1.3) * R * 0.28f * amp;
                float rr = R * (0.78f + 0.22f * amp + 0.05f * (float) Math.sin(sec * 3 + i));
                p.setShader(new RadialGradient(cx + ox, cy + oy, rr, (cols[i] & 0x00FFFFFF) | 0xCC000000, cols[i] & 0x00FFFFFF, Shader.TileMode.CLAMP));
                c.drawCircle(cx + ox, cy + oy, rr, p);
            }
            // parlak çekirdek
            p.setShader(new RadialGradient(cx, cy, R * (0.55f + 0.2f * lv), 0xEEFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R * (0.55f + 0.2f * lv), p);
            p.setShader(null);
            // mikrofon simgesi
            p.setColor(0xFF0C0F16);
            float mw = 9 * d, mh = 15 * d;
            r.set(cx - mw, cy - mh - 4 * d, cx + mw, cy + mh * 0.55f);
            c.drawRoundRect(r, mw, mw, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3.2f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            path.reset();
            path.addArc(new RectF(cx - 15 * d, cy - 14 * d, cx + 15 * d, cy + 16 * d), 20, 140);
            c.drawPath(path, p);
            c.drawLine(cx, cy + 16 * d, cx, cy + 23 * d, p);
            p.setStyle(Paint.Style.FILL);
            // dalga çizgileri (kürenin iki yanında)
            if (!wait) for (int side = -1; side <= 1; side += 2) {
                for (int i = 0; i < 6; i++) {
                    float x = cx + side * (R + 26 * d + i * 14 * d);
                    float hh = (4 + 26 * lv * (float) Math.abs(Math.sin(sec * 7 + i * 0.9 + side))) * d * (1 - i * 0.12f);
                    p.setColor(blend(0xFF22D3EE, 0xFFA855F7, i / 5f) & 0x00FFFFFF | ((int) (230 * (1 - i * 0.13f)) << 24));
                    r.set(x - 2.5f * d, cy - hh, x + 2.5f * d, cy + hh);
                    c.drawRoundRect(r, 2.5f * d, 2.5f * d, p);
                }
            }
        }

        // söz
        p.setShader(null);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(med);
        String s = label == null ? "" : label;
        float ts = 30 * d;
        p.setTextSize(ts);
        while (p.measureText(s) > w - 60 * d && ts > 18 * d) {
            ts -= d;
            p.setTextSize(ts);
        }
        p.setColor(0xFFF5F7FB);
        c.drawText(s, cx, 232 * d, p);
        if (hint != null && !hint.isEmpty()) {
            p.setTypeface(light);
            p.setTextSize(17 * d);
            p.setColor(0xFF8A94A6);
            c.drawText(hint, cx, 266 * d, p);
        }
    }

    private static int lighten(int c) {
        return blend(c, 0xFFFFFFFF, 0.45f);
    }

    private static int blend(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }
}
