package tr.rx300.launcher;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * Tam ekran müzik sayfasının çizimi (tasarım 1280×720). Kapak resmi gelmediği için şarkı adından renk üretilir.
 * Dokunma alanları: B_PREV, B_PLAY, B_NEXT, B_BACK, B_PHONE.
 */
final class MusicArt {
    static final int B_PREV = 0, B_PLAY = 1, B_NEXT = 2, B_BACK = 3, B_PHONE = 4;
    final RectF[] hit = {new RectF(), new RectF(), new RectF(), new RectF(), new RectF()};
    int down = -1;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), wave = new Path(), clip = new Path();
    private final RectF r = new RectF();
    private final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface bold = Typeface.DEFAULT_BOLD;
    private String hueKey;
    private int c1, c2, c3;
    /** Renkler ya da boyut değişince yeniden kurulan gölgelendiriciler (her karede değil). */
    private Shader bg1, bg2, coverSh;
    private String shKey;

    /** Şarkı (yoksa sanatçı) adından üç uyumlu renk. */
    private void colors(String key) {
        if (key.equals(hueKey)) return;
        hueKey = key;
        float h = (key.hashCode() & 0x7fffffff) % 360;
        c1 = hsv(h, 0.65f, 0.85f);
        c2 = hsv((h + 40) % 360, 0.70f, 0.60f);
        c3 = hsv((h + 200) % 360, 0.55f, 0.35f);
    }

    private static int hsv(float h, float s, float v) {
        float c = v * s, x = c * (1 - Math.abs((h / 60f) % 2 - 1)), m = v - c;
        float r = 0, g = 0, b = 0;
        if (h < 60) { r = c; g = x; } else if (h < 120) { r = x; g = c; } else if (h < 180) { g = c; b = x; }
        else if (h < 240) { g = x; b = c; } else if (h < 300) { r = x; b = c; } else { r = c; b = x; }
        return 0xFF000000 | (Math.round((r + m) * 255) << 16) | (Math.round((g + m) * 255) << 8) | Math.round((b + m) * 255);
    }

    /** Değişmeyen katman (zemin, yazılar, düğmeler): yalnız şarkı/durum/basılı düğme değişince yeniden çizilir. */
    private android.graphics.Bitmap layer;
    private String layerKey;
    private static final java.util.Locale TR = new java.util.Locale("tr", "TR");

    /**
     * @param state 0 çalmıyor, 1 çalıyor, 2 Bluetooth bağlı değil
     * @param t     animasyon zamanı (ms)
     */
    void draw(Canvas c, float w, float h, String title, String artist, int state, long t, android.graphics.Bitmap art) {
        int iw = Math.round(w), ih = Math.round(h);
        if (iw <= 0 || ih <= 0) return;
        String key = iw + "x" + ih + "|" + title + "|" + artist + "|" + state + "|" + down + "|" + System.identityHashCode(art);
        if (layer == null || layer.getWidth() != iw || layer.getHeight() != ih) {
            release();
            layer = android.graphics.Bitmap.createBitmap(iw, ih, android.graphics.Bitmap.Config.ARGB_8888);
        }
        if (!key.equals(layerKey)) {
            layerKey = key;
            paint(new Canvas(layer), w, h, title, artist, state, t, art, true);
        }
        // her karede: hazır katman + yalnız hareketli parçalar (kapak dalgaları, eşitleyici)
        c.drawBitmap(layer, 0, 0, null);
        paint(c, w, h, title, artist, state, t, art, false);
    }

    /** Sayfa kapanınca katmanı bırak (~3,4 MB). */
    void release() {
        if (layer != null) layer.recycle();
        layer = null;
        layerKey = null;
    }

    private void paint(Canvas c, float w, float h, String title, String artist, int state, long t, android.graphics.Bitmap art, boolean stat) {
        boolean dyn = !stat;
        float k = Math.min(w / 1280f, h / 720f);
        boolean has = title != null && !title.isEmpty();
        String ti = has ? title : state == 2 ? "Telefon bağlı değil" : "Şarkı bilgisi yok";
        String ar = artist != null && !artist.isEmpty() ? artist : state == 2 ? "Telefonun Bluetooth'unu aç" : "";
        colors(has ? title + "|" + ar : "rx");
        if (!has) {           // şarkı yokken gri tonlar
            c1 = 0xFF4B5563;
            c2 = 0xFF1F2937;
            c3 = 0xFF111827;
            hueKey = null;
        }

        float cx0 = 96 * k, cy0 = 150 * k, cs = 420 * k;
        String key = c1 + "/" + c2 + "/" + c3 + "/" + w + "x" + h;
        if (!key.equals(shKey)) {
            shKey = key;
            bg1 = new RadialGradient(260 * k, 240 * k, 620 * k, (c2 & 0x00FFFFFF) | 0x88000000, c2 & 0x00FFFFFF, Shader.TileMode.CLAMP);
            bg2 = new RadialGradient(1120 * k, 700 * k, 560 * k, (c3 & 0x00FFFFFF) | 0x77000000, c3 & 0x00FFFFFF, Shader.TileMode.CLAMP);
            coverSh = new LinearGradient(cx0, cy0, cx0 + cs, cy0 + cs, c1, c2, Shader.TileMode.CLAMP);
        }
        if (stat) {
        // arka plan: koyu zemin + şarkı renginde iki yumuşak hale
        c.drawColor(0xFF07090D);
        p.setShader(bg1);
        c.drawRect(0, 0, w, h, p);
        p.setShader(bg2);
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // üst satır
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(light);
        p.setTextSize(24 * k);
        p.setColor(0xFFE5E7EB);
        c.drawText("‹  Müzik", 32 * k, 46 * k, p);
        hit[B_BACK].set(0, 0, 260 * k, 80 * k);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setTypeface(med);
        p.setTextSize(17 * k);
        String ph = "Bluetooth ayarları";
        float pw = p.measureText(ph);
        r.set(w - 40 * k - pw - 36 * k, 20 * k, w - 40 * k, 62 * k);
        hit[B_PHONE].set(r.left - 10 * k, 0, w, 80 * k);
        p.setColor(down == B_PHONE ? 0x40FFFFFF : 0x1FFFFFFF);
        c.drawRoundRect(r, 21 * k, 21 * k, p);
        p.setColor(0xFFD1D5DB);
        c.drawText(ph, r.right - 18 * k, r.centerY() + 6 * k, p);

        // kapak: şarkı rengi, dalgalar ve sanatçının baş harfi
        r.set(cx0, cy0, cx0 + cs, cy0 + cs);
        p.setShader(coverSh);
        c.drawRoundRect(r, 32 * k, 32 * k, p);
        p.setShader(null);
        }
        r.set(cx0, cy0, cx0 + cs, cy0 + cs);
        if (dyn && art == null) {
        c.save();
        clip.reset();
        clip.addRoundRect(r, 32 * k, 32 * k, Path.Direction.CW);
        c.clipPath(clip);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.5f * k);
        float ph0 = state == 1 ? t / 900f : 0;
        for (int i = 0; i < 7; i++) {
            p.setColor((0x00FFFFFF) | ((int) (70 - i * 8) << 24));
            wave.reset();
            float y0 = cy0 + cs * (0.55f + i * 0.06f);
            for (int s = 0; s <= 40; s++) {
                float x = cx0 + cs * s / 40f;
                float y = y0 + (float) Math.sin(s * 0.35 + ph0 + i * 0.7) * cs * 0.04f * (1 + i * 0.12f);
                if (s == 0) wave.moveTo(x, y);
                else wave.lineTo(x, y);
            }
            c.drawPath(wave, p);
        }
        p.setStyle(Paint.Style.FILL);
        c.restore();
        }
        String ini = (ar.isEmpty() ? ti : ar).substring(0, 1).toUpperCase(TR);
        if (art != null) {
            if (stat) {
            clip.reset();
            clip.addRoundRect(r, 32 * k, 32 * k, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            c.drawBitmap(art, null, r, p);
            c.restore();
            }
        } else if (dyn) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(bold);
            p.setTextSize(170 * k);
            p.setColor(0x40FFFFFF);
            c.drawText(has ? ini : "♪", cx0 + cs / 2, cy0 + cs * 0.47f, p);
        }

        // sağ: durum, şarkı adı, sanatçı
        float x0 = 600 * k, x1 = w - 60 * k;
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(med);
        p.setTextSize(16 * k);
        p.setLetterSpacing(0.16f);
        p.setColor(state == 1 ? lighten(c1) : 0xFF9CA3AF);
        String lab = state == 1 ? "BLUETOOTH · ÇALIYOR" : state == 2 ? "BLUETOOTH" : "BLUETOOTH · DURAKLATILDI";
        if (stat) c.drawText(lab, x0, 214 * k, p);
        float eqx = x0 + p.measureText(lab) + 16 * k;
        p.setLetterSpacing(0);
        // eşitleyici çubukları
        if (dyn && state == 1) {
            for (int i = 0; i < 4; i++) {
                float bh = (6 + 14 * (float) Math.abs(Math.sin(t / 180.0 + i * 1.3))) * k;
                r.set(eqx + i * 9 * k, 212 * k - bh, eqx + 5 * k + i * 9 * k, 212 * k);
                p.setColor(lighten(c1));
                c.drawRoundRect(r, 2 * k, 2 * k, p);
            }
        }
        if (!stat) return;
        p.setTypeface(bold);
        float ts = 54 * k;
        p.setTextSize(ts);
        String[] lines = wrap(ti, x1 - x0, 2);
        p.setColor(0xFFFFFFFF);
        float y = 290 * k;
        for (String ln : lines) {
            c.drawText(ln, x0, y, p);
            y += ts * 1.15f;
        }
        p.setTypeface(light);
        p.setTextSize(30 * k);
        p.setColor(0xFFCBD5E1);
        c.drawText(fit(ar, x1 - x0), x0, y + 10 * k, p);

        // denetimler
        float by = 560 * k;
        float pr = 74 * k, sr = 50 * k;
        float pcx = x0 + 230 * k;
        button(c, pcx - 190 * k, by, sr, B_PREV, false, k);
        button(c, pcx, by, pr, B_PLAY, state == 1, k);
        button(c, pcx + 190 * k, by, sr, B_NEXT, false, k);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(light);
        p.setTextSize(15 * k);
        p.setColor(0xFF6B7280);
        c.drawText("ekranı sağa/sola kaydır: önceki/sonraki şarkı", x0, 688 * k, p);
    }

    private void button(Canvas c, float x, float y, float rad, int id, boolean playing, float k) {
        hit[id].set(x - rad - 14 * k, y - rad - 14 * k, x + rad + 14 * k, y + rad + 14 * k);
        boolean pressed = down == id;
        if (id == B_PLAY) {
            p.setColor(pressed ? 0xFFE5E7EB : 0xFFFFFFFF);
            c.drawCircle(x, y, rad * (pressed ? 0.95f : 1f), p);
        } else {
            p.setColor(pressed ? 0x40FFFFFF : 0x1AFFFFFF);
            c.drawCircle(x, y, rad, p);
        }
        int ic = id == B_PLAY ? 0xFF0B0E13 : 0xFFF3F4F6;
        p.setColor(ic);
        float s = rad * 0.42f;
        path.reset();
        if (id == B_PLAY) {
            if (playing) {
                r.set(x - s * 0.75f, y - s, x - s * 0.2f, y + s);
                c.drawRoundRect(r, 4 * k, 4 * k, p);
                r.set(x + s * 0.2f, y - s, x + s * 0.75f, y + s);
                c.drawRoundRect(r, 4 * k, 4 * k, p);
                return;
            }
            path.moveTo(x - s * 0.6f, y - s);
            path.lineTo(x + s, y);
            path.lineTo(x - s * 0.6f, y + s);
            path.close();
        } else {
            float dir = id == B_NEXT ? 1 : -1;
            for (int i = 0; i < 2; i++) {
                float o = (i == 0 ? -s * 0.55f : s * 0.25f) * dir;
                path.moveTo(x + o - s * 0.45f * dir, y - s * 0.7f);
                path.lineTo(x + o + s * 0.45f * dir, y);
                path.lineTo(x + o - s * 0.45f * dir, y + s * 0.7f);
                path.close();
            }
            float bx = x + s * 0.72f * dir;
            c.drawRect(bx - 2.5f * k, y - s * 0.7f, bx + 2.5f * k, y + s * 0.7f, p);
        }
        c.drawPath(path, p);
    }

    private String[] wrap(String s, float max, int lines) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        String rest = s.trim();
        while (!rest.isEmpty() && out.size() < lines) {
            if (p.measureText(rest) <= max) {
                out.add(rest);
                break;
            }
            int cut = rest.length();
            while (cut > 1 && p.measureText(rest, 0, cut) > max) cut--;
            int sp = rest.lastIndexOf(' ', cut);
            if (sp > cut / 2) cut = sp;
            if (out.size() == lines - 1) {
                out.add(fit(rest, max));
                break;
            }
            out.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        return out.toArray(new String[0]);
    }

    private String fit(String s, float max) {
        if (p.measureText(s) <= max) return s;
        int n = s.length();
        while (n > 1 && p.measureText(s.substring(0, n) + "…") > max) n--;
        return s.substring(0, n).trim() + "…";
    }

    private static int lighten(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return 0xFF000000 | ((r + (255 - r) / 2) << 16) | ((g + (255 - g) / 2) << 8) | (b + (255 - b) / 2);
    }
}
