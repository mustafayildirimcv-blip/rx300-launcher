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
    private float cx, top, bot, half;          // gövde merkezi, ön/arka uç, yarı genişlik
    private Path body, glassF, glassR, cabin;
    private Shader bodyG, rimG, glassFG, glassRG, bg;
    // akışlar: her biri kübik bezier {x0,y0,x1,y1,x2,y2,x3,y3}, taraf (0 sürücü, 1 yolcu)
    private float[][] faceS, feetS, upS;
    private int[] faceSide, feetSide, upSide;
    private final RectF[] seats = new RectF[4];
    /** Sıcaklık düğmeleri (dokunma için): 0 sürücü −, 1 sürücü +, 2 yolcu −, 3 yolcu +. Her çizimde güncellenir. */
    final RectF[] btn = {new RectF(), new RectF(), new RectF(), new RectF()};
    int pressed = -1;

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
        k = Math.min(w / 1280f, h / 480f);
        cx = w / 2f;
        top = h * 0.04f;
        bot = h * 0.985f;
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

    /** t: milisaniye (animasyon zamanı). */
    void draw(Canvas c, int w, int h, Air a, long t) {
        if (w != cw || h != ch || body == null) layout(w, h);
        boolean run = a.valid && (a.on || a.defog);   // buğu çözme klimayı da çalıştırır
        int cl = color(a.tL), cr = color(a.tR);
        float secs = t / 1000f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(secs * 1.6f);

        p.setStyle(Paint.Style.FILL);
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
        c.drawRoundRect(new RectF(cx - half - 16 * k, my, cx - half + 2 * k, my + 10 * k), 5 * k, 5 * k, p);
        c.drawRoundRect(new RectF(cx + half - 2 * k, my, cx + half + 16 * k, my + 10 * k), 5 * k, 5 * k, p);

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
        c.drawRoundRect(new RectF(cx - half * 0.86f, vy - 5 * k, cx + half * 0.86f, vy + 5 * k), 5 * k, 5 * k, p);
        for (int i = 0; i < 4; i++) {
            float x = faceS[i * 3 + 1][0];
            int col = run && a.face ? (i < 2 ? cl : cr) : 0xFF3A4656;
            if (run && a.face) glow(c, x, vy, 26 * k, alpha(col, 150));
            p.setColor(col);
            c.drawRoundRect(new RectF(x - 11 * k, vy - 2.5f * k, x + 11 * k, vy + 2.5f * k), 3 * k, 3 * k, p);
        }

        // ön cam ısıtma parıltısı, arka cam ısıtma telleri
        boolean wind = a.valid && (a.defog || (run && a.up));
        if (wind) {
            int wc = a.defog ? 0xFFFFFFFF : 0;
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

        // yanlarda büyük sıcaklıklar
        float lx = Math.min(cx - half - 60 * k, w * 0.30f), rx = Math.max(cx + half + 60 * k, w * 0.70f);
        side(c, lx, a.tL, "SÜRÜCÜ", run ? cl : 0xFF4A5564, run, Paint.Align.RIGHT, 0);
        side(c, rx, a.tR, "YOLCU", run ? cr : 0xFF4A5564, run, Paint.Align.LEFT, 2);

        // sol: hava yönü; sağ: AUTO / A/C / iç hava; üst: fan
        modes(c, lx, a, run);
        chips(c, rx, a, run);
        fan(c, a, run);

        if (!run) {
            p.setTypeface(Typeface.DEFAULT);
            p.setTextSize(17 * k);
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(0xFF8A93A3);
            c.drawText(a.valid ? "Klima kapalı" : "Klima bilgisi bekleniyor", cx, (top + bot) / 2 + 6 * k, p);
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
        RectF back = new RectF(s.left + s.width() * 0.06f, s.top + s.height() * 0.62f, s.right - s.width() * 0.06f, s.bottom);
        RectF cush = new RectF(s.left + s.width() * 0.10f, s.top, s.right - s.width() * 0.10f, s.top + s.height() * 0.66f);
        RectF head = new RectF(s.centerX() - s.width() * 0.2f, s.bottom - s.height() * 0.06f, s.centerX() + s.width() * 0.2f, s.bottom + s.height() * 0.08f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF1A2330);
        c.drawRoundRect(cush, 12 * k, 12 * k, p);
        p.setColor(0xFF222D3C);
        c.drawRoundRect(back, 10 * k, 10 * k, p);
        c.drawRoundRect(head, 6 * k, 6 * k, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth((lit ? 1.6f : 1f) * k);
        p.setColor(lit ? alpha(col, 200) : 0xFF2E3A4A);
        c.drawRoundRect(cush, 12 * k, 12 * k, p);
        c.drawRoundRect(back, 10 * k, 10 * k, p);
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

    private void side(Canvas c, float x, float t, String label, int col, boolean run, Paint.Align al, int bi) {
        float y = top + (bot - top) * 0.25f;
        p.setTextAlign(al);
        p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        p.setTextSize(78 * k);
        p.setColor(run ? 0xFFF3F6FA : 0xFF5A6474);
        c.drawText(tempText(t), x, y, p);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(13 * k);
        p.setColor(col);
        c.drawText(label, x, y + 26 * k, p);
        float bw = 46 * k, bx = al == Paint.Align.RIGHT ? x - bw : x;
        p.setColor(col);
        c.drawRoundRect(new RectF(bx, y + 36 * k, bx + bw, y + 39 * k), 2 * k, 2 * k, p);
        controls(c, x, y, t, col, run, al, bi);
    }

    /** Sıcaklık düğmesi biçimi: 0 yuvarlak − +, 1 ısı şeridi, 2 kadran, 3 kapsül. */
    int btnStyle = 3;

    private static float tempFrac(float t) {
        if (Float.isNaN(t)) return 0.5f;
        if (t < 0) return 0;
        if (t > 90) return 1;
        return Math.max(0, Math.min(1, (t - 16) / 14f));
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

    private void controls(Canvas c, float x, float y, float t, int col, boolean run, Paint.Align al, int bi) {
        boolean right = al == Paint.Align.RIGHT;
        int fg = run ? 0xFFF3F6FA : 0xFF5A6474;
        float f = tempFrac(t);
        if (btnStyle == 1) {
            // ısı şeridi: sıcaklığın dış yanında dikey çubuk; üstü sıcak, altı soğuk
            float bw = 10 * k, bh = 150 * k;
            float bx = right ? x + 34 * k : x - 34 * k - bw;
            float by0 = y - 72 * k, by1 = by0 + bh;
            RectF bar = new RectF(bx, by0, bx + bw, by1);
            p.setShader(new LinearGradient(0, by1, 0, by0, new int[]{0xFF2E86FF, 0xFF9FE0FF, 0xFFFFB566, 0xFFFF5530},
                    new float[]{0, 0.4f, 0.65f, 1}, Shader.TileMode.CLAMP));
            p.setAlpha(run ? 255 : 90);
            c.drawRoundRect(bar, bw / 2, bw / 2, p);
            p.setShader(null);
            p.setAlpha(255);
            float ty = by1 - f * bh;
            if (run) glow(c, bar.centerX(), ty, 22 * k, alpha(col, 160));
            p.setColor(0xFFFFFFFF);
            c.drawCircle(bar.centerX(), ty, 9 * k, p);
            p.setColor(col);
            c.drawCircle(bar.centerX(), ty, 5 * k, p);
            // oklar: üst + , alt −
            float ax = bar.centerX();
            boolean pu = pressed == bi + 1, pd = pressed == bi;
            if (pu) glow(c, ax, by0 - 26 * k, 26 * k, alpha(0xFFFF8A4C, 150));
            if (pd) glow(c, ax, by1 + 26 * k, 26 * k, alpha(0xFF4C9BFF, 150));
            chevron(c, ax, by0 - 24 * k, 10 * k, true, pu ? 0xFFFFB566 : fg);
            chevron(c, ax, by1 + 24 * k, 10 * k, false, pd ? 0xFF9FE0FF : fg);
            btn[bi + 1].set(ax - 30 * k, by0 - 54 * k, ax + 30 * k, by0 + bh * 0.5f);
            btn[bi].set(ax - 30 * k, by0 + bh * 0.5f, ax + 30 * k, by1 + 54 * k);
        } else if (btnStyle == 2) {
            // kadran: sıcaklığın altında yay; uçlarda − ve +
            float r = 70 * k, ccx = right ? x - r - 10 * k : x + r + 10 * k, ccy = y + 104 * k;
            RectF arc = new RectF(ccx - r, ccy - r, ccx + r, ccy + r);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(7 * k);
            int n = 24;
            for (int i = 0; i < n; i++) {            // renkli yay: parça parça
                float a0 = 200 + 140f * i / n, a1 = 200 + 140f * (i + 1) / n;
                float m = (i + 0.5f) / n;
                p.setColor(alpha(color(16 + 14 * m), run ? 255 : 80));
                tmpPath.rewind();
                tmpPath.addArc(arc, a0, a1 - a0 + 0.8f);
                c.drawPath(tmpPath, p);
            }
            p.setStyle(Paint.Style.FILL);
            double ang = Math.toRadians(200 + 140 * f);
            float tx = ccx + (float) Math.cos(ang) * r, ty = ccy + (float) Math.sin(ang) * r;
            if (run) glow(c, tx, ty, 22 * k, alpha(col, 170));
            p.setColor(0xFFFFFFFF);
            c.drawCircle(tx, ty, 9 * k, p);
            p.setColor(col);
            c.drawCircle(tx, ty, 5 * k, p);
            double a0 = Math.toRadians(200), a1 = Math.toRadians(340);
            float mx = ccx + (float) Math.cos(a0) * r, my = ccy + (float) Math.sin(a0) * r + 30 * k;
            float px = ccx + (float) Math.cos(a1) * r, py = ccy + (float) Math.sin(a1) * r + 30 * k;
            boolean pd = pressed == bi, pu = pressed == bi + 1;
            for (int i = 0; i < 2; i++) {
                float bx = i == 0 ? mx : px, byy = i == 0 ? my : py;
                boolean pr = i == 0 ? pd : pu;
                if (pr) glow(c, bx, byy, 30 * k, alpha(i == 0 ? 0xFF4C9BFF : 0xFFFF8A4C, 160));
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(3f * k);
                p.setColor(pr ? (i == 0 ? 0xFF9FE0FF : 0xFFFFB566) : fg);
                c.drawLine(bx - 9 * k, byy, bx + 9 * k, byy, p);
                if (i == 1) c.drawLine(bx, byy - 9 * k, bx, byy + 9 * k, p);
                p.setStyle(Paint.Style.FILL);
            }
            btn[bi].set(mx - 34 * k, my - 34 * k, mx + 34 * k, my + 34 * k);
            btn[bi + 1].set(px - 34 * k, py - 34 * k, px + 34 * k, py + 34 * k);
        } else if (btnStyle == 3) {
            // kapsül: üst yarı sıcak (˄), alt yarı serin (˅)
            float w2 = 58 * k, h2 = 128 * k;
            float bx = right ? x + 30 * k : x - 30 * k - w2, by = y - 78 * k;
            RectF cap = new RectF(bx, by, bx + w2, by + h2);
            RectF up = new RectF(bx, by, bx + w2, by + h2 / 2), dn = new RectF(bx, by + h2 / 2, bx + w2, by + h2);
            boolean pu = pressed == bi + 1, pd = pressed == bi;
            p.setShader(new LinearGradient(0, by, 0, by + h2, new int[]{alpha(0xFFFF8A4C, pu ? 150 : 60), 0x10FFFFFF, alpha(0xFF4C9BFF, pd ? 150 : 60)},
                    new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
            c.drawRoundRect(cap, w2 / 2, w2 / 2, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.3f * k);
            p.setColor(0x40FFFFFF);
            c.drawRoundRect(cap, w2 / 2, w2 / 2, p);
            c.drawLine(bx + 12 * k, by + h2 / 2, bx + w2 - 12 * k, by + h2 / 2, p);
            p.setStyle(Paint.Style.FILL);
            chevron(c, up.centerX(), up.centerY() + 2 * k, 11 * k, true, pu ? 0xFFFFD2A8 : (run ? 0xFFFFC08A : fg));
            chevron(c, dn.centerX(), dn.centerY() - 2 * k, 11 * k, false, pd ? 0xFFCDEBFF : (run ? 0xFF9FD4FF : fg));
            btn[bi + 1].set(up.left - 10 * k, up.top - 10 * k, up.right + 10 * k, up.bottom);
            btn[bi].set(dn.left - 10 * k, dn.top, dn.right + 10 * k, dn.bottom + 10 * k);
        } else {
            float s = 52 * k, g = 12 * k, by = y + 52 * k;
            float x0 = right ? x - 2 * s - g : x;
            btn[bi].set(x0, by, x0 + s, by + s);
            btn[bi + 1].set(x0 + s + g, by, x0 + 2 * s + g, by + s);
            for (int i = 0; i < 2; i++) {
                RectF r = btn[bi + i];
                boolean pr = pressed == bi + i;
                p.setStyle(Paint.Style.FILL);
                p.setColor(pr ? alpha(col, 90) : 0x1AFFFFFF);
                c.drawRoundRect(r, s / 2, s / 2, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.4f * k);
                p.setColor(pr ? col : 0x40FFFFFF);
                c.drawRoundRect(r, s / 2, s / 2, p);
                p.setStrokeWidth(3f * k);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(fg);
                float m = s * 0.22f;
                c.drawLine(r.centerX() - m, r.centerY(), r.centerX() + m, r.centerY(), p);
                if (i == 1) c.drawLine(r.centerX(), r.centerY() - m, r.centerX(), r.centerY() + m, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
    }

    private final Path tmpPath = new Path();

    private void pill(Canvas c, float x, float y, String txt, boolean on, Paint.Align al) {
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(13 * k);
        float tw = p.measureText(txt) + 24 * k, hh = 26 * k;
        float l = al == Paint.Align.RIGHT ? x - tw : x;
        RectF r = new RectF(l, y, l + tw, y + hh);
        p.setStyle(Paint.Style.FILL);
        p.setColor(on ? 0x332E86FF : 0x14FFFFFF);
        c.drawRoundRect(r, hh / 2, hh / 2, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * k);
        p.setColor(on ? 0xFF5CB8FF : 0x26FFFFFF);
        c.drawRoundRect(r, hh / 2, hh / 2, p);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(on ? 0xFFE3F2FF : 0xFF5F6978);
        c.drawText(txt, r.centerX(), r.centerY() + 4.5f * k, p);
    }

    private void modes(Canvas c, float x, Air a, boolean run) {
        float y = top + (bot - top) * 0.58f;
        String[] lab = {"YÜZ", "AYAK", "ÖN CAM", "BUĞU"};
        boolean d = a.valid && a.defog;
        boolean[] on = {run && a.face && !d, run && a.feet && !d, run && a.up && !d, d};
        for (int i = 0; i < 4; i++) pill(c, x, y + i * 34 * k, lab[i], on[i], Paint.Align.RIGHT);
    }

    private void chips(Canvas c, float x, Air a, boolean run) {
        float y = top + (bot - top) * 0.58f;
        String[] lab = {"AUTO", "A/C", "İÇ HAVA", "ARKA CAM"};
        boolean[] on = {run && a.auto, run && a.ac, run && a.recirc, a.valid && a.rear};
        for (int i = 0; i < 4; i++) pill(c, x, y + i * 34 * k, lab[i], on[i], Paint.Align.LEFT);
    }

    /** Fan: sol sütunda "FAN" ve 5 kademe çubuğu. */
    private void fan(Canvas c, Air a, boolean run) {
        float lx = Math.min(cx - half - 60 * k, cw * 0.30f);
        float y = top + (bot - top) * 0.58f + 4 * 34 * k + 12 * k, gap = 16 * k;
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(12 * k);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(run ? 0xFF7C8796 : 0xFF4A5564);
        c.drawText("FAN", lx - 5 * gap - 4 * k, y + 4 * k, p);
        for (int i = 0; i < 5; i++) {
            boolean on = run && i < a.fan;
            float bh = (8 + i * 4) * k, x = lx - (4 - i) * gap - 8 * k;
            p.setColor(on ? 0xFF7CC8FF : 0x30FFFFFF);
            c.drawRoundRect(new RectF(x, y + 8 * k - bh, x + 8 * k, y + 8 * k), 2 * k, 2 * k, p);
        }
        if (true) return;
        float r = 3.5f * k, x0 = cx - 2 * gap;
        for (int i = 0; i < 5; i++) {
            boolean on = run && i < a.fan;
            if (on) {
                p.setColor(0x405CB8FF);
                c.drawCircle(x0 + i * gap, y, r * 2.4f, p);
            }
            p.setColor(on ? 0xFF7CC8FF : 0x30FFFFFF);
            c.drawCircle(x0 + i * gap, y, r, p);
        }
    }
}
