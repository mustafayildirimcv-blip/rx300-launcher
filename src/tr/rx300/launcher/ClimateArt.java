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
 * Klima sayfasının hareketli sahnesi: araba üstten, ince parlak hatlarla.
 * Açık yönlerden (yüz / ayak / ön cam) koltuklara akan ışık parçacıkları; sürücü ve yolcu tarafı
 * kendi sıcaklığının renginde (soğuk mavi → sıcak turuncu) hafifçe parlar; arka cam ısıtması camda yanar.
 * Parçacık hızı ve sayısı fan kademesine bağlı. Sadece android.graphics (bilgisayarda da çizilip kontrol edilir).
 */
final class ClimateArt {
    /** Sahnenin gösterdiği durum. */
    static final class Air {
        boolean valid, on, auto, ac, recirc, face, feet, up, rear, defog;   // defog: ön cam buğu çözme (en güçlü)
        int fan;                 // 0..5
        float tL = Float.NaN, tR = Float.NaN;   // °C; LO = -1, HI = 99, bilinmiyor = NaN
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int cw, ch;
    private float k;
    // araba geometrisi (piksel)
    private float cx, top, bot, half, barH, barTop;          // gövde merkezi, ön/arka uç, yarı genişlik
    private Path body, glassF, glassR, cabin;
    private Shader bodyG, rimG, glassFG, glassRG, bg;
    // akışlar: her biri kübik bezier {x0,y0,x1,y1,x2,y2,x3,y3}, taraf (0 sürücü, 1 yolcu)
    private float[][] faceS, feetS, upS;
    private int[] faceSide, feetSide, upSide;
    private final RectF[] seats = new RectF[4];

    static float tempOf(int raw) {
        if (raw == 0) return -1;
        if (raw == 0xFF) return 99;
        if (raw > 0 && raw < 0xFE) return raw / 2f;
        return Float.NaN;
    }

    /** Sıcaklığa göre renk. */
    static int color(float t) {
        if (Float.isNaN(t)) return 0xFF7CC4FF;
        if (t <= 17) return 0xFF2E86FF;
        if (t >= 28) return 0xFFFF5530;
        if (t <= 21) return mix(0xFF2E86FF, 0xFF9FE0FF, (t - 17) / 4f);
        if (t <= 24) return mix(0xFF9FE0FF, 0xFFFFB566, (t - 21) / 3f);
        return mix(0xFFFFB566, 0xFFFF5530, (t - 24) / 4f);
    }

    static int mix(int a, int b, float f) {
        f = Math.max(0, Math.min(1, f));
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * f);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * f);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static int alpha(int col, int a) {
        return (Math.max(0, Math.min(255, a)) << 24) | (col & 0x00FFFFFF);
    }

    static String tempText(float t) {
        if (Float.isNaN(t)) return "--";
        if (t < 0) return "LO";
        if (t > 90) return "HI";
        return String.format(java.util.Locale.GERMANY, "%.1f°", t);
    }

    // ------------------------------------------------------------ geometri

    private void layout(int w, int h) {
        cw = w;
        ch = h;
        k = Math.min(w / 1280f, h / 640f);
        cx = w / 2f;
        barH = 96 * k;
        barTop = h - barH - 14 * k;
        top = h * 0.03f;
        bot = barTop - 18 * k;
        float L = bot - top;
        half = L * 0.235f;                         // gövde yarı genişliği
        bg = new RadialGradient(cx, h * 0.5f, Math.max(w, h) * 0.6f, 0xFF132033, 0xFF05080D, Shader.TileMode.CLAMP);
        // gövde: önde daralan, köşeleri yuvarlak üstten silüet
        body = new Path();
        body.moveTo(cx, top);
        body.cubicTo(cx + half * 0.80f, top, cx + half * 0.98f, top + L * 0.06f, cx + half, top + L * 0.22f);
        body.lineTo(cx + half, top + L * 0.80f);
        body.cubicTo(cx + half, top + L * 0.95f, cx + half * 0.85f, bot, cx, bot);
        body.cubicTo(cx - half * 0.85f, bot, cx - half, top + L * 0.95f, cx - half, top + L * 0.80f);
        body.lineTo(cx - half, top + L * 0.22f);
        body.cubicTo(cx - half * 0.98f, top + L * 0.06f, cx - half * 0.80f, top, cx, top);
        body.close();
        bodyG = new LinearGradient(cx - half, 0, cx + half, 0,
                new int[]{0xFF0F1622, 0xFF1C2635, 0xFF0F1622}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP);
        rimG = new LinearGradient(0, top, 0, bot, 0xCC9FC3EA, 0x445A7090, Shader.TileMode.CLAMP);
        // ön cam (yamuk), arka cam
        float fy0 = top + L * 0.20f, fy1 = top + L * 0.31f;
        glassF = new Path();
        glassF.moveTo(cx - half * 0.80f, fy0);
        glassF.quadTo(cx, fy0 - L * 0.035f, cx + half * 0.80f, fy0);
        glassF.lineTo(cx + half * 0.86f, fy1);
        glassF.quadTo(cx, fy1 - L * 0.02f, cx - half * 0.86f, fy1);
        glassF.close();
        glassFG = new LinearGradient(0, fy0, 0, fy1, 0xFF22344C, 0xFF101A28, Shader.TileMode.CLAMP);
        float ry0 = top + L * 0.82f, ry1 = top + L * 0.90f;
        glassR = new Path();
        glassR.moveTo(cx - half * 0.84f, ry0);
        glassR.quadTo(cx, ry0 + L * 0.015f, cx + half * 0.84f, ry0);
        glassR.lineTo(cx + half * 0.74f, ry1);
        glassR.quadTo(cx, ry1 + L * 0.02f, cx - half * 0.74f, ry1);
        glassR.close();
        glassRG = new LinearGradient(0, ry0, 0, ry1, 0xFF101A28, 0xFF1B2A3E, Shader.TileMode.CLAMP);
        // kabin içi (koltukların durduğu alan)
        cabin = new Path();
        RectF cr = new RectF(cx - half * 0.86f, fy1 + L * 0.01f, cx + half * 0.86f, ry0 - L * 0.01f);
        cabin.addRoundRect(cr, 18 * k, 18 * k, Path.Direction.CW);
        // koltuklar: ön sol (sürücü), ön sağ, arka sol, arka sağ
        float sw = half * 0.62f, sh = L * 0.17f, gapX = half * 0.12f;
        float frontY = top + L * 0.43f, rearY = top + L * 0.64f;
        seats[0] = new RectF(cx - gapX - sw, frontY, cx - gapX, frontY + sh);
        seats[1] = new RectF(cx + gapX, frontY, cx + gapX + sw, frontY + sh);
        seats[2] = new RectF(cx - gapX - sw, rearY, cx - gapX, rearY + sh * 0.9f);
        seats[3] = new RectF(cx + gapX, rearY, cx + gapX + sw, rearY + sh * 0.9f);
        // menfezler (konsolun ön yüzü, camın hemen arkası)
        float vy = fy1 + L * 0.035f;
        float[] vx = {cx - half * 0.78f, cx - half * 0.16f, cx + half * 0.16f, cx + half * 0.78f};
        // yüz: menfezden o taraftaki koltuğun başına (sırtlığın üstü)
        faceS = new float[12][];
        faceSide = new int[12];
        int n = 0;
        for (int i = 0; i < 4; i++) {
            int side = i < 2 ? 0 : 1;
            RectF s = seats[side];
            for (int j = 0; j < 3; j++) {
                float off = (j - 1) * s.width() * 0.30f + (i % 2 == 0 ? -1 : 1) * s.width() * 0.06f;
                float hx = s.centerX() + off, hy = s.top + s.height() * 0.80f;
                float x0 = vx[i] + (j - 1) * 5 * k, y0 = vy + 3 * k;
                faceS[n] = new float[]{x0, y0, x0 + (j - 1) * 6 * k, y0 + L * 0.10f, hx, hy - L * 0.14f, hx, hy};
                faceSide[n++] = side;
            }
        }
        // ayak: konsolun altından koltuğun önüne
        feetS = new float[8][];
        feetSide = new int[8];
        n = 0;
        for (int side = 0; side < 2; side++) {
            RectF s = seats[side];
            for (int j = 0; j < 4; j++) {
                float fx = s.left + s.width() * (0.08f + 0.84f * j / 3f), fy = s.top + s.height() * 0.55f;
                float x0 = s.left + s.width() * (0.25f + 0.5f * j / 3f), y0 = vy + L * 0.025f;
                feetS[n] = new float[]{x0, y0, x0, y0 + L * 0.06f, fx, fy - L * 0.08f, fx, fy};
                feetSide[n++] = side;
            }
        }
        // ön cam: konsolun önünden camın üstüne doğru yelpaze
        upS = new float[10][];
        upSide = new int[10];
        for (int j = 0; j < 10; j++) {
            float f = (j + 0.5f) / 10f;
            float x0 = cx - half * 0.7f + half * 1.4f * f, y0 = fy1 - L * 0.005f;
            float x3 = cx - half * 0.95f + half * 1.9f * f, y3 = fy0 - L * 0.01f;
            upS[j] = new float[]{x0, y0, x0, y0 - L * 0.04f, x3, y3 + L * 0.04f, x3, y3};
            upSide[j] = f < 0.5f ? 0 : 1;
        }
    }

    // ------------------------------------------------------------ çizim

    /** Değişmeyen katman (zemin, araba, koltuklar, sıcaklıklar, alt çubuk): yalnız klima durumu ya da basılı düğme değişince çizilir. */
    private android.graphics.Bitmap layer;
    private String layerKey;

    /** t: milisaniye (animasyon zamanı). */
    void draw(Canvas c, int w, int h, Air a, long t) {
        if (w <= 0 || h <= 0) return;
        if (w != cw || h != ch || body == null) layout(w, h);
        if (layer == null || layer.getWidth() != w || layer.getHeight() != h) {
            release();
            layer = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        }
        String key = a.valid + "," + a.on + "," + a.auto + "," + a.ac + "," + a.recirc + "," + a.face + "," + a.feet + ","
                + a.up + "," + a.rear + "," + a.defog + "," + a.fan + "," + a.tL + "," + a.tR + "," + down;
        if (!key.equals(layerKey)) {
            paintStatic(new Canvas(layer), w, h, a);
            layerKey = key;
        }
        // her karede: hazır katman + yalnız hareketli parçalar (cam parıltısı, arka cam telleri, hava akışı)
        c.drawBitmap(layer, 0, 0, null);
        paintMoving(c, a, t);
    }

    /** Sayfa kapanınca katmanı bırak. */
    void release() {
        if (layer != null) layer.recycle();
        layer = null;
        layerKey = null;
    }

    private void paintStatic(Canvas c, int w, int h, Air a) {
        boolean run = a.valid && (a.on || a.defog);   // buğu çözme klimayı da çalıştırır
        int cl = color(a.tL), cr = color(a.tR);
        final float pulse = 0.5f;                       // koltuk ışığı sabit (katmanda)

        p.setStyle(Paint.Style.FILL);
        // Önbellek yeniden çizilirken önceki karenin yazıları tamamen silinmeli.
        p.setAlpha(255);
        p.setShader(bg);
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // zemin ışığı (arabanın altında, açıkken sıcaklık renginde)
        if (run) {
            glow(c, cx - half * 0.5f, (top + bot) / 2, half * 2.2f, alpha(cl, 40));
            glow(c, cx + half * 0.5f, (top + bot) / 2, half * 2.2f, alpha(cr, 40));
        }

        // gövde
        p.setShader(bodyG);
        c.drawPath(body, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f * k);
        p.setShader(rimG);
        c.drawPath(body, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        // aynalar
        float L = bot - top, my = top + L * 0.27f;
        p.setColor(0xFF1C2635);
        tr1.set(cx - half - 16 * k, my, cx - half + 2 * k, my + 10 * k);
        c.drawRoundRect(tr1, 5 * k, 5 * k, p);
        tr1.set(cx + half - 2 * k, my, cx + half + 16 * k, my + 10 * k);
        c.drawRoundRect(tr1, 5 * k, 5 * k, p);

        // camlar
        p.setShader(glassFG);
        c.drawPath(glassF, p);
        p.setShader(glassRG);
        c.drawPath(glassR, p);
        p.setShader(null);

        // kabin ve sıcaklık bölgeleri
        p.setColor(0xFF0A0F17);
        c.drawPath(cabin, p);
        if (run) {
            float fanF = 0.45f + 0.11f * a.fan;
            int al = (int) (70 + 60 * fanF * (0.75f + 0.25f * pulse));
            glow(c, seats[0].centerX(), seats[0].centerY(), seats[0].width() * 1.25f, alpha(cl, al));
            glow(c, seats[1].centerX(), seats[1].centerY(), seats[1].width() * 1.25f, alpha(cr, al));
        }
        // koltuklar
        for (int i = 0; i < 4; i++) seat(c, seats[i], run ? (i % 2 == 0 ? cl : cr) : 0xFF3A4656, i < 2 && run);
        // direksiyon (sürücü önünde, üstten görünüm)
        RectF s0 = seats[0];
        float wy = s0.top - L * 0.035f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(5 * k);
        p.setColor(0xFFB8C6D8);
        c.drawLine(s0.left + s0.width() * 0.12f, wy, s0.right - s0.width() * 0.12f, wy, p);
        p.setStrokeWidth(3 * k);
        p.setColor(0xFF5B6B80);
        c.drawLine(s0.centerX(), wy, s0.centerX(), wy - L * 0.03f, p);
        p.setStyle(Paint.Style.FILL);
        // konsol çizgisi ve menfezler
        float vy = faceS[0][1];
        p.setColor(0xFF1E2938);
        tr1.set(cx - half * 0.86f, vy - 5 * k, cx + half * 0.86f, vy + 5 * k);
        c.drawRoundRect(tr1, 5 * k, 5 * k, p);
        for (int i = 0; i < 4; i++) {
            float x = faceS[i * 3 + 1][0];
            int col = run && a.face ? (i < 2 ? cl : cr) : 0xFF3A4656;
            if (run && a.face) glow(c, x, vy, 26 * k, alpha(col, 150));
            p.setColor(col);
            tr1.set(x - 11 * k, vy - 2.5f * k, x + 11 * k, vy + 2.5f * k);
            c.drawRoundRect(tr1, 3 * k, 3 * k, p);
        }

        // yanlarda büyük sıcaklıklar
        float lx = Math.min(cx - half - 60 * k, w * 0.30f), rx = Math.max(cx + half + 60 * k, w * 0.70f);
        side(c, lx, a.tL, "SÜRÜCÜ", run ? cl : 0xFF4A5564, run, Paint.Align.RIGHT);
        side(c, rx, a.tR, "YOLCU", run ? cr : 0xFF4A5564, run, Paint.Align.LEFT);

        bar(c, w, a, run, cl, cr);

        if (!run) {
            p.setTypeface(Typeface.DEFAULT);
            p.setTextSize(17 * k);
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(0xFF8A93A3);
            c.drawText(a.valid ? "Klima kapalı" : "Klima bilgisi bekleniyor", cx, (top + bot) / 2 + 6 * k, p);
        }
    }

    private void paintMoving(Canvas c, Air a, long t) {
        boolean run = a.valid && (a.on || a.defog);
        int cl = color(a.tL), cr = color(a.tR);
        float secs = t / 1000f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(secs * 1.6f);
        float L = bot - top;
        // ön cam ısıtma parıltısı, arka cam ısıtma telleri
        boolean wind = a.valid && (a.defog || (run && a.up));
        if (wind) {
            for (int j = 0; j < 5; j++) {
                float f = (j + 0.5f) / 5f;
                int col = a.defog ? mix(f < 0.5f ? cl : cr, 0xFFFFFFFF, 0.35f) : (f < 0.5f ? cl : cr);
                glow(c, cx - half * 0.6f + half * 1.2f * f, top + L * 0.24f, half * (a.defog ? 0.6f : 0.45f), alpha(col, (int) ((a.defog ? 110 : 60) + 50 * pulse)));
            }
            if (a.defog) {
                // buğu çözme: camın kenarında parlak hat
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.2f * k);
                p.setColor(alpha(0xFFFFFFFF, (int) (120 + 100 * pulse)));
                c.drawPath(glassF, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
        if (a.valid && a.rear) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.6f * k);
            for (int j = 0; j < 4; j++) {
                float y = top + L * (0.835f + 0.016f * j);
                p.setColor(alpha(0xFFFF7A3C, (int) (140 + 100 * pulse)));
                c.drawLine(cx - half * 0.66f + j * 3 * k, y, cx + half * 0.66f - j * 3 * k, y, p);
            }
            p.setStyle(Paint.Style.FILL);
        }

        // parçacıklar
        if (run) {
            float speed = 0.28f + a.fan * 0.12f;      // bezier turu / sn
            int per = 1 + (a.fan + 1) / 2;             // akış başına iz (1..4)
            if (a.defog) particles(c, upS, upSide, cl, cr, secs, speed * 1.5f, per + 2, 3);
            else if (a.up) particles(c, upS, upSide, cl, cr, secs, speed * 0.9f, Math.max(2, per - 1), 3);
            if (a.feet && !a.defog) {
                // ayak boşluğu ışığı + aşağı akan izler
                for (int sd = 0; sd < 2; sd++) {
                    RectF st = seats[sd];
                    glow(c, st.centerX(), st.top + st.height() * 0.05f, st.width() * 0.7f, alpha(sd == 0 ? cl : cr, (int) (90 + 40 * pulse)));
                }
                particles(c, feetS, feetSide, cl, cr, secs, speed * 0.8f, per + 1, 11);
            }
            if (a.face && !a.defog) particles(c, faceS, faceSide, cl, cr, secs, speed, per, 29);
        }

    }

    /** Yumuşak ışık lekesi (radyal gradyan). */
    private void glow(Canvas c, float x, float y, float r, int col) {
        if (r <= 0) return;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x, y, r, col, col & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    private void seat(Canvas c, RectF s, int col, boolean lit) {
        // üstten: önde oturak, arkada sırtlık ve başlık
        tr1.set(s.left + s.width() * 0.06f, s.top + s.height() * 0.62f, s.right - s.width() * 0.06f, s.bottom);
        tr2.set(s.left + s.width() * 0.10f, s.top, s.right - s.width() * 0.10f, s.top + s.height() * 0.66f);
        tr3.set(s.centerX() - s.width() * 0.2f, s.bottom - s.height() * 0.06f, s.centerX() + s.width() * 0.2f, s.bottom + s.height() * 0.08f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF1A2330);
        c.drawRoundRect(tr2, 12 * k, 12 * k, p);
        p.setColor(0xFF222D3C);
        c.drawRoundRect(tr1, 10 * k, 10 * k, p);
        c.drawRoundRect(tr3, 6 * k, 6 * k, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth((lit ? 1.6f : 1f) * k);
        p.setColor(lit ? alpha(col, 200) : 0xFF2E3A4A);
        c.drawRoundRect(tr2, 12 * k, 12 * k, p);
        c.drawRoundRect(tr1, 10 * k, 10 * k, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Akışlar boyunca kayan ışık çizgileri: kısa, uca doğru incelen, başta ve sonda sönen hava izleri. */
    private void particles(Canvas c, float[][] S, int[] side, int cl, int cr, float secs, float speed, int per, int seed) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < S.length; i++) {
            float[] b = S[i];
            int col = side[i] == 0 ? cl : cr, hi = mix(col, 0xFFFFFFFF, 0.5f);
            for (int q = 0; q < per; q++) {
                float u = frac(secs * speed + (q / (float) per) + hash(seed + i * 7) * 0.61f);
                float fade = (float) Math.sin(Math.PI * u);
                float x0 = bez(b[0], b[2], b[4], b[6], u), y0 = bez(b[1], b[3], b[5], b[7], u);
                float prev = x0, prevY = y0;
                // iz: 4 parça, gittikçe sönük ve ince
                for (int sgm = 1; sgm <= 4; sgm++) {
                    float uu = Math.max(0, u - sgm * 0.05f);
                    float x = bez(b[0], b[2], b[4], b[6], uu), y = bez(b[1], b[3], b[5], b[7], uu);
                    float f = 1f - (sgm - 1) / 4f;
                    p.setStrokeWidth((sgm == 1 ? 3.2f : 2.4f * f) * k);
                    p.setColor(alpha(sgm == 1 ? hi : col, (int) (230 * fade * f)));
                    c.drawLine(prev, prevY, x, y, p);
                    prev = x;
                    prevY = y;
                }
                p.setStrokeWidth(9 * k);
                p.setColor(alpha(col, (int) (40 * fade)));
                c.drawLine(x0, y0, bez(b[0], b[2], b[4], b[6], Math.max(0, u - 0.08f)), bez(b[1], b[3], b[5], b[7], Math.max(0, u - 0.08f)), p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static float bez(float a, float b, float c, float d, float t) {
        float m = 1 - t;
        return m * m * m * a + 3 * m * m * t * b + 3 * m * t * t * c + t * t * t * d;
    }

    private static float frac(float v) {
        return v - (float) Math.floor(v);
    }

    private static float hash(int n) {
        n = (n << 13) ^ n;
        return ((n * (n * n * 15731 + 789221) + 1376312589) & 0x7fffffff) / (float) 0x7fffffff;
    }

    private void side(Canvas c, float x, float t, String label, int col, boolean run, Paint.Align al) {
        float y = top + (bot - top) * 0.42f;
        p.setTextAlign(al);
        p.setTypeface(lightTf);
        p.setTextSize(78 * k);
        p.setColor(run ? 0xFFF3F6FA : 0xFF5A6474);
        c.drawText(tempText(t), x, y, p);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(13 * k);
        p.setColor(col);
        c.drawText(label, x, y + 26 * k, p);
        float bw = 46 * k, bx = al == Paint.Align.RIGHT ? x - bw : x;
        p.setColor(col);
        tr1.set(bx, y + 36 * k, bx + bw, y + 39 * k);
        c.drawRoundRect(tr1, 2 * k, 2 * k, p);
    }

    // ------------------------------------------------------------ alt düğme çubuğu (soldan sağa, sürücüden yolcuya)
    static final int B_POWER = 0, B_LDN = 1, B_LUP = 2, B_M0 = 3, B_M1 = 4, B_M2 = 5, B_M3 = 6, B_DEFOG = 7, B_REAR = 8,
            B_FDN = 9, B_FUP = 10, B_AUTO = 11, B_AC = 12, B_REC = 13, B_RDN = 14, B_RUP = 15;
    /** Dokunma alanları (B_ kimlikleriyle); her çizimde güncellenir. */
    final RectF[] hit = new RectF[16];
    private final RectF tr1 = new RectF(), tr2 = new RectF(), tr3 = new RectF(), brR = new RectF();
    private final RectF[] cellR = new RectF[13];
    private final Typeface lightTf = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final LinearGradient[] capGrad = new LinearGradient[2];
    private final float[] capGradL = new float[2], capGradR = new float[2];
    private final int[] capGradSt = {-1, -1};
    private static final float[] WTS = {1.0f, 1.5f, 1.0f, 1.2f, 1.0f, 1.2f, 1.0f, 1.0f, 2.3f, 1.0f, 0.85f, 1.05f, 1.5f};
    private static final int[] GRP_BEFORE = {0, 1, 1, 0, 0, 0, 1, 0, 1, 1, 0, 0, 1};
    private static final float[] GRAD_POS = {0f, 0.5f, 1f};
    int down = -1;           // basılı düğme

    {
        for (int i = 0; i < hit.length; i++) hit[i] = new RectF();
        for (int i = 0; i < cellR.length; i++) cellR[i] = new RectF();
    }

    /** Hava yönü sırası: 0 YÜZ, 1 YÜZ+AYAK, 2 AYAK, 3 AYAK+CAM, -1 yok. */
    float barTop() {
        return barTop;
    }

    static int modeIndex(Air a) {
        if (!a.valid || !a.on) return -1;
        if (a.face && a.feet) return 1;
        if (a.face) return 0;
        if (a.feet && a.up) return 3;
        if (a.feet) return 2;
        return -1;
    }

    private void cell(Canvas c, RectF r, String txt, boolean on, boolean pr, int onCol) {
        float rr = Math.min(14 * k, r.height() / 2);
        tr1.set(r.left + 3 * k, r.top + 3 * k, r.right - 3 * k, r.bottom - 3 * k);
        if (on || pr) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(pr ? alpha(onCol, 110) : alpha(onCol, 48));
            c.drawRoundRect(tr1, rr, rr, p);
        }
        if (txt != null) label(c, txt, r, on ? 0xFFEAF5FF : 0xFF7C8696);
        if (on) {                                      // ince ışık çizgisi: yanık düğmenin altında
            p.setColor(onCol);
            tr1.set(r.centerX() - 10 * k, r.bottom - 7 * k, r.centerX() + 10 * k, r.bottom - 5 * k);
            c.drawRoundRect(tr1, k, k, p);
        }
    }

    /** Düğme grubunun ortak zemini. */
    private void group(Canvas c, RectF a, RectF b) {
        tr1.set(a.left, a.top, b.right, b.bottom);
        float rr = Math.min(16 * k, tr1.height() / 2);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x10FFFFFF);
        c.drawRoundRect(tr1, rr, rr, p);
    }

    private void label(Canvas c, String txt, RectF r, int col) {
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        float sz = 14 * k;
        p.setTextSize(sz);
        int cut = Math.max(txt.indexOf(' '), txt.indexOf('+'));
        if (cut > 0 && p.measureText(txt) > r.width() - 10 * k) {
            // iki satır: "YÜZ+" / "AYAK", "ARKA" / "CAM"
            String a1 = txt.charAt(cut) == '+' ? txt.substring(0, cut + 1) : txt.substring(0, cut), a2 = txt.substring(cut + 1);
            sz = 14 * k;
            p.setTextSize(sz);
            while (sz > 9 * k && Math.max(p.measureText(a1), p.measureText(a2)) > r.width() - 8 * k) {
                sz -= 0.5f * k;
                p.setTextSize(sz);
            }
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(col);
            c.drawText(a1, r.centerX(), r.centerY() - sz * 0.2f, p);
            c.drawText(a2, r.centerX(), r.centerY() + sz * 0.95f, p);
            return;
        }
        while (sz > 9 * k && p.measureText(txt) > r.width() - 10 * k) {
            sz -= 0.5f * k;
            p.setTextSize(sz);
        }
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(col);
        c.drawText(txt, r.centerX(), r.centerY() + sz * 0.36f, p);
    }

    private void bar(Canvas c, int w, Air a, boolean run, int cl, int cr) {
        float m = 14 * k, gap = 2 * k, grp = 20 * k;
        brR.set(m, barTop, w - m, barTop + barH);
        RectF br = brR;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xE60C121A);
        c.drawRoundRect(br, 24 * k, 24 * k, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1f * k);
        p.setColor(0x1AFFFFFF);
        c.drawRoundRect(br, 24 * k, 24 * k, p);
        p.setStyle(Paint.Style.FILL);
        // genişlik payları: KAPAT | sürücü | 4 yön | buğu, arka | fan | AUTO A/C iç | yolcu
        float tot = 0;
        for (float x : WTS) tot += x;
        int gaps = 0, grps = 0;
        for (int i = 1; i < WTS.length; i++) if (GRP_BEFORE[i] == 1) grps++; else gaps++;
        float inner = br.width() - 2 * 10 * k - gaps * gap - grps * grp;
        float u = inner / tot, x = br.left + 10 * k, y0 = br.top + 12 * k, y1 = br.bottom - 12 * k;
        for (int i = 0; i < WTS.length; i++) {
            if (i > 0) x += GRP_BEFORE[i] == 1 ? grp : gap;
            cellR[i].set(x, y0, x + WTS[i] * u, y1);
            x += WTS[i] * u;
        }
        int blue = 0xFF5CB8FF;
        group(c, cellR[2], cellR[5]);
        group(c, cellR[6], cellR[7]);
        group(c, cellR[9], cellR[11]);
        // KAPAT (kırmızı, en solda)
        RectF pw = cellR[0];
        hit[B_POWER].set(pw);
        float rr = Math.min(16 * k, pw.height() / 2);
        p.setColor(down == B_POWER ? 0xFFB91C1C : run ? 0xFFDC2626 : 0x33DC2626);
        c.drawRoundRect(pw, rr, rr, p);
        if (!run) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * k);
            p.setColor(0xFFDC2626);
            c.drawRoundRect(pw, rr, rr, p);
            p.setStyle(Paint.Style.FILL);
        }
        label(c, run ? "KAPAT" : "AÇ", pw, 0xFFFFFFFF);
        // sıcaklıklar
        tempCell(c, cellR[1], a.tL, cl, run, B_LDN, B_LUP);
        tempCell(c, cellR[12], a.tR, cr, run, B_RDN, B_RUP);
        // hava yönü
        int mi = modeIndex(a);
        String[] ml = {"YÜZ", "YÜZ+AYAK", "AYAK", "AYAK+CAM"};
        for (int i = 0; i < 4; i++) {
            hit[B_M0 + i].set(cellR[2 + i]);
            cell(c, cellR[2 + i], ml[i], mi == i && !a.defog, down == B_M0 + i, blue);
        }
        hit[B_DEFOG].set(cellR[6]);
        cell(c, cellR[6], "BUĞU", a.valid && a.defog, down == B_DEFOG, 0xFFFFB566);
        hit[B_REAR].set(cellR[7]);
        cell(c, cellR[7], "ARKA CAM", a.valid && a.rear, down == B_REAR, 0xFFFF8A4C);
        // fan: −  ▮▮▮▯▯  +
        RectF fr = cellR[8];
        group(c, fr, fr);
        float fw = fr.height() * 0.85f;
        tr2.set(fr.left, fr.top, fr.left + fw, fr.bottom);
        tr3.set(fr.right - fw, fr.top, fr.right, fr.bottom);
        hit[B_FDN].set(tr2);
        hit[B_FUP].set(tr3);
        for (int i = 0; i < 2; i++) {
            RectF r = i == 0 ? tr2 : tr3;
            boolean pr = down == (i == 0 ? B_FDN : B_FUP);
            if (pr) {
                p.setColor(alpha(blue, 110));
                c.drawRoundRect(r, rr, rr, p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3f * k);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(run ? 0xFFE6ECF4 : 0xFF5A6474);
            float s2 = 8 * k;
            c.drawLine(r.centerX() - s2, r.centerY(), r.centerX() + s2, r.centerY(), p);
            if (i == 1) c.drawLine(r.centerX(), r.centerY() - s2, r.centerX(), r.centerY() + s2, p);
            p.setStyle(Paint.Style.FILL);
        }
        float bx0 = tr2.right + 4 * k, bx1 = tr3.left - 4 * k, bwid = (bx1 - bx0) / 5f;
        for (int i = 0; i < 5; i++) {
            float bh = fr.height() * (0.22f + 0.11f * i), bx = bx0 + i * bwid + bwid * 0.2f;
            p.setColor(run && i < a.fan ? 0xFF7CC8FF : 0x30FFFFFF);
            tr1.set(bx, fr.centerY() + fr.height() * 0.3f - bh, bx + bwid * 0.6f, fr.centerY() + fr.height() * 0.3f);
            c.drawRoundRect(tr1, 2 * k, 2 * k, p);
        }
        hit[B_AUTO].set(cellR[9]);
        cell(c, cellR[9], "AUTO", run && a.auto, down == B_AUTO, blue);
        hit[B_AC].set(cellR[10]);
        cell(c, cellR[10], "A/C", run && a.ac, down == B_AC, blue);
        hit[B_REC].set(cellR[11]);
        cell(c, cellR[11], "İÇ HAVA", run && a.recirc, down == B_REC, blue);
    }

    /** Yatay sıcaklık kapsülü: sol yarı ˅ (serin), orta değer, sağ yarı ˄ (sıcak). */
    private void tempCell(Canvas c, RectF r, float t, int col, boolean run, int idDn, int idUp) {
        float rr = r.height() / 2;
        boolean pd = down == idDn, pu = down == idUp;
        int slot = idDn == B_LDN ? 0 : 1;
        int stKey = (pd ? 1 : 0) | (pu ? 2 : 0);
        if (capGrad[slot] == null || capGradSt[slot] != stKey || capGradL[slot] != r.left || capGradR[slot] != r.right) {
            capGradL[slot] = r.left; capGradR[slot] = r.right; capGradSt[slot] = stKey;
            capGrad[slot] = new LinearGradient(r.left, 0, r.right, 0,
                    new int[]{alpha(0xFF4C9BFF, pd ? 150 : 34), 0x0EFFFFFF, alpha(0xFFFF8A4C, pu ? 150 : 34)},
                    GRAD_POS, Shader.TileMode.CLAMP);
        }
        p.setShader(capGrad[slot]);
        c.drawRoundRect(r, rr, rr, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1f * k);
        p.setColor(0x1FFFFFFF);
        c.drawRoundRect(r, rr, rr, p);
        p.setStyle(Paint.Style.FILL);
        tr2.set(r.left, r.top, r.centerX(), r.bottom);
        tr3.set(r.centerX(), r.top, r.right, r.bottom);
        hit[idDn].set(tr2);
        hit[idUp].set(tr3);
        chevron(c, tr2.centerX(), tr2.centerY(), 10 * k, false, pd ? 0xFFCDEBFF : run ? 0xFF9FD4FF : 0xFF5A6474);
        chevron(c, tr3.centerX(), tr3.centerY(), 10 * k, true, pu ? 0xFFFFD2A8 : run ? 0xFFFFC08A : 0xFF5A6474);
        p.setTypeface(Theme.medium());
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1f * k);
        p.setColor(0x26FFFFFF);
        c.drawLine(r.centerX(), r.top + r.height() * 0.28f, r.centerX(), r.bottom - r.height() * 0.28f, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void chevron(Canvas c, float x, float y, float s, boolean up, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3f * k);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(col);
        float d = up ? -1 : 1;
        c.drawLine(x - s, y - d * s * 0.5f, x, y + d * s * 0.5f, p);
        c.drawLine(x, y + d * s * 0.5f, x + s, y - d * s * 0.5f, p);
        p.setStyle(Paint.Style.FILL);
    }


}
