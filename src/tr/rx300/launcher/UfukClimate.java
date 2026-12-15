package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * Ufuk tasarımında klima sayfası: ortada yukarıdan bakılan araç (cam tavandan içi görünür), menfezlerden
 * koltuklara akan hava; solda sürücü, sağda yolcu sıcaklığı; altta KAPAT ve 5 kademeli fan.
 * 1280×720 tasarımında çizilir, u = genişlik / 1280.
 */
final class UfukClimate extends View {
    interface Act {
        void send(int cmd);

        void mode(int i);

        void fan(int n);

        void power();

        void back();
    }

    private final Act act;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();
    private float u = 1, ox, oy;
    private Ufuk.Pal pal;
    private Climate.State st;
    private final Typeface thin = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private Shader sky, glow, body;
    private int key;

    private static final int B_BACK = 1, B_LDN = 2, B_LUP = 3, B_RDN = 4, B_RUP = 5, B_POWER = 6,
            B_MODE = 10, B_AUTO = 20, B_AC = 21, B_REC = 22, B_DEF = 23, B_FAN = 30;
    private final int[] hid = new int[32];
    private final RectF[] hr = new RectF[32];
    private int hn, down = -1;

    UfukClimate(Context c, Act act) {
        super(c);
        this.act = act;
        for (int i = 0; i < hr.length; i++) hr[i] = new RectF();
    }

    void set(Climate.State s) {
        st = s;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        u = Math.min(w / 1280f, h / 720f);
        ox = (w - 1280 * u) / 2f;
        oy = (h - 720 * u) / 2f;
        key = 0;
    }

    private boolean on() {
        return st != null && st.valid && st.power;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0) return;
        Ufuk.Pal pl = Ufuk.pal(getContext());
        if (pl != pal) {
            pal = pl;
            key = 0;
        }
        if (key == 0) {
            key = 1;
            float hz = oy + 380 * u;
            sky = new LinearGradient(0, 0, 0, hz, pal.skyTop, pal.dark ? pal.skyBot : pal.skyBot, Shader.TileMode.CLAMP);
            glow = new RadialGradient(ox + 640 * u, oy + 470 * u, 260 * u, new int[]{Ufuk.alpha(pal.acc, pal.dark ? 0x40 : 0x2C), Ufuk.alpha(pal.acc, 0)}, null, Shader.TileMode.CLAMP);
            body = pal.dark
                    ? new LinearGradient(30, 0, 330, 0, new int[]{0xFF161E2C, 0xFF0A0E16, 0xFF161E2C}, null, Shader.TileMode.CLAMP)
                    : new LinearGradient(30, 0, 330, 0, new int[]{0xFFE2E8F0, 0xFFFCFDFF, 0xFFE2E8F0}, null, Shader.TileMode.CLAMP);
        }
        hn = 0;
        // zemin
        c.drawColor(pal.dark ? pal.ground : pal.skyBot);
        p.setShader(sky);
        float hz = oy + 380 * u;
        c.drawRect(0, 0, w, hz, p);
        p.setShader(null);
        p.setColor(Ufuk.alpha(pal.acc, 0x80));
        c.drawRect(0, hz - Math.max(1, u * .5f), w, hz + Math.max(1, u * .5f), p);
        p.setShader(glow);
        c.drawRect(0, 150 * u, w, h, p);
        p.setShader(null);

        c.save();
        c.translate(ox, oy);
        c.scale(u, u);
        long t = SystemClock.uptimeMillis();
        drawCar(c, t);
        drawSide(c, true);
        drawSide(c, false);
        drawModes(c);
        drawBottom(c);
        // geri: halka + ok + kalın başlık
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ufuk.alpha(pal.acc, down == B_BACK ? 0x40 : 0x1C));
        c.drawCircle(70, 48, 27, p);
        stroke(Ufuk.alpha(pal.acc, 0xDD), 1.6f);
        c.drawCircle(70, 48, 27, p);
        stroke(pal.txt, 3.2f);
        c.drawLine(74, 37, 63, 48, p);
        c.drawLine(63, 48, 74, 59, p);
        text(c, "Klima", 112, 57, 26, med, pal.txt, Paint.Align.LEFT);
        hit(B_BACK, 20, 0, 260, 96);
        c.restore();
        if (on()) postInvalidateDelayed(40);
    }

    // ------------------------------------------------------------ araç
    private void bodyPath(Path b) {
        b.rewind();
        b.moveTo(180, 4);
        b.cubicTo(258, 4, 306, 26, 316, 80);
        b.cubicTo(326, 130, 330, 170, 328, 220);
        b.lineTo(326, 430);
        b.cubicTo(330, 490, 330, 540, 318, 590);
        b.cubicTo(306, 630, 250, 640, 180, 640);
        b.cubicTo(110, 640, 54, 630, 42, 590);
        b.cubicTo(30, 540, 30, 490, 34, 430);
        b.lineTo(32, 220);
        b.cubicTo(30, 170, 34, 130, 44, 80);
        b.cubicTo(54, 26, 102, 4, 180, 4);
        b.close();
    }

    private final Path bp = new Path();

    private void drawCar(Canvas c, long t) {
        int line = pal.dark ? 0xFF96C8F0 : 0xFF465468;
        int glass = pal.dark ? 0xFF18283E : 0xFFBECEE2;
        int cab = pal.dark ? 0xFF080C14 : 0xFFECF0F6;
        int seat = pal.dark ? 0xFF243244 : 0xFFD6DDE8;
        c.save();
        c.translate(480 + 16, 64 + 16);
        c.scale(0.8f, 0.8f);
        bodyPath(bp);
        // gölge
        c.save();
        c.translate(0, 8);
        p.setStyle(Paint.Style.FILL);
        p.setColor(pal.dark ? 0x80000000 : 0x2E000000);
        c.drawPath(bp, p);
        c.restore();
        // aynalar
        for (float mx : new float[]{14, 346}) {
            r.set(mx - 18, 214 - 11, mx + 18, 214 + 11);
            p.setStyle(Paint.Style.FILL);
            p.setColor(pal.dark ? 0xFF101620 : 0xFFECF0F6);
            c.drawOval(r, p);
            stroke(Ufuk.alpha(line, 0xCC), 1.2f);
            c.drawOval(r, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setShader(body);
        c.drawPath(bp, p);
        p.setShader(null);
        stroke(Ufuk.alpha(line, 0xE6), 1.6f);
        c.drawPath(bp, p);
        // kaput çizgileri
        stroke(Ufuk.alpha(line, 0x5A), 1);
        path.rewind();
        path.moveTo(120, 30);
        path.cubicTo(120, 80, 100, 120, 100, 168);
        path.moveTo(240, 30);
        path.cubicTo(240, 80, 260, 120, 260, 168);
        c.drawPath(path, p);
        // ön cam (buğu açıksa camda ince çizgiler)
        p.setStyle(Paint.Style.FILL);
        p.setColor(glass);
        path.rewind();
        path.moveTo(84, 170);
        path.cubicTo(140, 158, 220, 158, 276, 170);
        path.lineTo(298, 246);
        path.cubicTo(220, 236, 140, 236, 62, 246);
        path.close();
        c.drawPath(path, p);
        // kabin
        r.set(66, 250, 294, 520);
        p.setColor(cab);
        c.drawRoundRect(r, 26, 26, p);
        stroke(Ufuk.alpha(line, 0x80), 1);
        c.drawRoundRect(r, 26, 26, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(seat);
        r.set(76, 254, 284, 282);
        c.drawRoundRect(r, 12, 12, p);
        // koltuk parlaması
        if (on()) {
            for (int k = 0; k < 2; k++) {
                float x = k == 0 ? 122 : 238;
                int col = k == 0 ? pal.cool : pal.warm;
                p.setShader(new RadialGradient(x, 346, 70, new int[]{Ufuk.alpha(col, 0x70), Ufuk.alpha(col, 0)}, null, Shader.TileMode.CLAMP));
                c.drawCircle(x, 346, 70, p);
                p.setShader(null);
            }
        }
        p.setColor(seat);
        for (float x : new float[]{122, 238}) {
            r.set(x - 42, 300, x + 42, 392);
            c.drawRoundRect(r, 22, 22, p);
            r.set(x - 34, 388, x + 34, 410);
            c.drawRoundRect(r, 10, 10, p);
            r.set(x - 18, 410, x + 18, 424);
            c.drawRoundRect(r, 7, 7, p);
        }
        p.setColor(Ufuk.alpha(seat, 0xCC));
        r.set(166, 296, 194, 400);
        c.drawRoundRect(r, 10, 10, p);
        stroke(Ufuk.alpha(line, 0xCC), 2);
        r.set(96, 280, 148, 304);
        c.drawOval(r, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(seat);
        r.set(84, 446, 276, 506);
        c.drawRoundRect(r, 22, 22, p);
        // arka cam
        p.setColor(glass);
        path.rewind();
        path.moveTo(84, 530);
        path.cubicTo(140, 526, 220, 526, 276, 530);
        path.lineTo(262, 590);
        path.cubicTo(210, 596, 150, 596, 98, 590);
        path.close();
        c.drawPath(path, p);
        // farlar, stoplar
        if (pal.dark) {
            stroke(0xE6FFFFFF, 3);
            path.rewind();
            path.moveTo(70, 40);
            path.cubicTo(90, 24, 118, 16, 130, 14);
            path.moveTo(290, 40);
            path.cubicTo(270, 24, 242, 16, 230, 14);
            c.drawPath(path, p);
        }
        stroke(0xD9E52626, 3);
        path.rewind();
        path.moveTo(62, 618);
        path.cubicTo(90, 630, 118, 634, 130, 634);
        path.moveTo(298, 618);
        path.cubicTo(270, 630, 242, 634, 230, 634);
        c.drawPath(path, p);
        // hava akışı
        if (on()) drawAir(c, t);
        c.restore();
        p.setStyle(Paint.Style.FILL);
        p.setPathEffect(null);
    }

    private void drawAir(Canvas c, long t) {
        int mode = ClimateCtl.modeIndex(st);       // 0 yüz, 1 yüz+ayak, 2 ayak, 3 ayak+cam
        boolean face = mode == 0 || mode == 1, feet = mode >= 1, screen = mode == 3 || st.frontDefog;
        int fan = Math.max(1, Math.min(Climate.FAN_MAX, st.fan));
        float phase = -(t % 100000) / 1000f * (18 + fan * 10);
        for (int side = 0; side < 2; side++) {
            int col = side == 0 ? pal.cool : pal.warm;
            float xv = side == 0 ? 110 : 250, xs = side == 0 ? 122 : 238, sg = side == 0 ? 1 : -1;
            if (face) {
                int n = 2 + Math.min(3, fan / 2);
                for (int k = 0; k < n; k++) {
                    float o = (k - (n - 1) / 2f) * 9;
                    path.rewind();
                    path.moveTo(xv + o * .5f, 262);
                    path.cubicTo(xv + o * .6f, 300, xs + o * 1.2f, 300, xs + o * 1.6f, 352);
                    flow(c, col, 2.4f, phase + k * 7, 262, 352);
                }
            }
            if (feet) {
                for (int k = 0; k < 3; k++) {
                    float o = (k - 1) * 8;
                    path.rewind();
                    path.moveTo(180 - sg * 16 + o * .3f, 282);
                    path.cubicTo(180 - sg * 30, 300, xs - sg * 6 + o, 300, xs - sg * 10 + o, 330);
                    flow(c, col, 1.6f, phase + k * 5, 282, 330);
                }
            }
            if (screen) {
                for (int k = 0; k < 3; k++) {
                    float x0 = 120 + side * 120 + k * 12;
                    path.rewind();
                    path.moveTo(x0, 256);
                    path.cubicTo(x0, 236, x0 - sg * 10, 214, x0 - sg * 14, 190);
                    flow(c, col, 1.8f, phase + k * 6, 256, 190);
                }
            }
        }
        p.setPathEffect(null);
        p.setShader(null);
    }

    private final java.util.HashMap<Long, Shader> flowCache = new java.util.HashMap<>();

    /** Akış çizgisi gölgelendiricisi (renk + yükseklik başına bir kez; 25 kare/sn'de çöp üretmesin). */
    private Shader flowShader(int col, float y0, float y1, boolean core) {
        long k = ((long) col << 32) ^ ((long) Float.floatToIntBits(y0) * 31 + Float.floatToIntBits(y1)) * 2 + (core ? 1 : 0);
        Shader s = flowCache.get(k);
        if (s == null) {
            if (flowCache.size() > 64) flowCache.clear();
            s = core ? new LinearGradient(0, y0, 0, y1, Ufuk.alpha(col, 0xF2), Ufuk.alpha(col, 0x10), Shader.TileMode.CLAMP)
                    : new LinearGradient(0, y0, 0, y1, Ufuk.alpha(col, 0x70), Ufuk.alpha(col, 0), Shader.TileMode.CLAMP);
            flowCache.put(k, s);
        }
        return s;
    }

    private void flow(Canvas c, int col, float wdt, float phase, float y0, float y1) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(wdt);
        p.setPathEffect(null);
        p.setShader(flowShader(col, y0, y1, false));
        c.drawPath(path, p);
        p.setShader(flowShader(col, y0, y1, true));
        p.setPathEffect(new DashPathEffect(new float[]{10, 12}, phase));
        c.drawPath(path, p);
        p.setPathEffect(null);
        p.setShader(null);
    }

    // ------------------------------------------------------------ yanlar
    private void drawSide(Canvas c, boolean left) {
        float x = left ? 60 : 1220;
        Paint.Align al = left ? Paint.Align.LEFT : Paint.Align.RIGHT;
        int col = on() ? (left ? pal.cool : pal.warm) : pal.faint;
        text(c, left ? "SÜRÜCÜ" : "YOLCU", x, 150, 14, med, pal.dim, al);
        String tt = st != null && st.valid ? ClimateArt.tempText(ClimateArt.tempOf(left ? st.tempL : st.tempR)) : "--";
        text(c, tt, x, 262, 120, thin, col, al);
        for (int i = 0; i < 2; i++) {
            boolean up = i == 1;
            float ux = left ? x + 24 + i * 64 : x - 24 - (1 - i) * 64;   // sağda da [aşağı][yukarı]
            float cy = 312;
            int id = left ? (up ? B_LUP : B_LDN) : (up ? B_RUP : B_RDN);
            p.setStyle(Paint.Style.FILL);
            p.setColor(down == id ? Ufuk.alpha(col, 0x38) : (pal.dark ? 0xBB0B121E : 0xCCFFFFFF));
            c.drawCircle(ux, cy, 24, p);
            stroke(Ufuk.alpha(col, down == id ? 0xFF : 0xB8), 1.5f);
            c.drawCircle(ux, cy, 24, p);
            stroke(col, 2);
            path.rewind();
            if (up) {
                path.moveTo(ux - 8, cy + 4);
                path.lineTo(ux, cy - 4);
                path.lineTo(ux + 8, cy + 4);
            } else {
                path.moveTo(ux - 8, cy - 4);
                path.lineTo(ux, cy + 4);
                path.lineTo(ux + 8, cy - 4);
            }
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            hit(id, ux - 32, cy - 32, ux + 32, cy + 32);
        }
    }

    private static final String[] MODES = {"YÜZ", "YÜZ + AYAK", "AYAK", "AYAK + CAM"};
    private static final String[] RIGHT = {"AUTO", "A/C", "İÇ HAVA", "BUĞU"};

    private void drawModes(Canvas c) {
        int m = on() ? ClimateCtl.modeIndex(st) : -1;
        for (int i = 0; i < 4; i++) option(c, MODES[i], 60, 420 + i * 48, m == i, true, B_MODE + i);
        boolean[] sel = {st != null && st.auto, st != null && st.ac, st != null && st.recirc, st != null && st.frontDefog};
        int[] ids = {B_AUTO, B_AC, B_REC, B_DEF};
        for (int i = 0; i < 4; i++) option(c, RIGHT[i], 1220, 420 + i * 48, on() && sel[i], false, ids[i]);
    }

    private void option(Canvas c, String s, float x, float y, boolean sel, boolean left, int id) {
        Typeface tf = sel ? med : light;
        p.setTypeface(tf);
        p.setTextSize(22);
        float w = p.measureText(s);
        float pillW = Math.max(w + 34, 150);
        float pl = left ? x - 16 : x - pillW + 16;
        if (sel || down == id) {
            r.set(pl, y - 28, pl + pillW, y + 14);
            p.setStyle(Paint.Style.FILL);
            p.setColor(down == id ? Ufuk.alpha(pal.acc, 0x30) : (pal.dark ? 0xCC0B121E : 0xDDFFFFFF));
            c.drawRoundRect(r, 12, 12, p);
            stroke(Ufuk.alpha(pal.acc, sel ? 0xCC : 0x70), 1.3f);
            c.drawRoundRect(r, 12, 12, p);
        }
        int col = down == id ? pal.acc : (sel ? pal.txt : pal.dim);
        text(c, s, x, y, 22, tf, col, left ? Paint.Align.LEFT : Paint.Align.RIGHT);
        if (left) hit(id, pl, y - 30, pl + pillW, y + 16);
        else hit(id, pl, y - 30, pl + pillW, y + 16);
    }

    private void drawBottom(Canvas c) {
        r.set(44, 658, 178, 704);
        p.setStyle(Paint.Style.FILL);
        p.setColor(down == B_POWER ? 0x44DC2626 : (pal.dark ? 0x30DC2626 : 0x1ADC2626));
        c.drawRoundRect(r, 14, 14, p);
        stroke(Ufuk.alpha(Ufuk.RED, 0xBB), 1.3f);
        c.drawRoundRect(r, 14, 14, p);
        text(c, "KAPAT", 111, 689, 20, med, Ufuk.RED, Paint.Align.CENTER);
        hit(B_POWER, 40, 650, 190, 712);
        int fan = st != null ? Math.max(0, Math.min(Climate.FAN_MAX, st.fan)) : 0;
        for (int i = 0; i < Climate.FAN_MAX; i++) {
            float hh = 8 + i * 6, x = 560 + i * 34;
            p.setColor(on() && i < fan ? pal.acc : pal.line);
            r.set(x, 694 - hh, x + 20, 694);
            c.drawRoundRect(r, 4, 4, p);
            hit(B_FAN + i + 1, x - 7, 640, x + 27, 712);
        }
        text(c, on() ? "fan " + fan : "kapalı", 740, 692, 16, light, pal.dim, Paint.Align.LEFT);
        text(c, on() ? (st.auto ? "otomatik" : "elle") : "dokun: AÇ", 1220, 690, 15, light, pal.dim, Paint.Align.RIGHT);
    }

    // ------------------------------------------------------------ yardımcılar
    private void stroke(int col, float w) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(col);
        p.setShader(null);
    }

    private void text(Canvas c, String s, float x, float y, float size, Typeface tf, int col, Paint.Align al) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setTypeface(tf);
        p.setTextSize(size);
        p.setColor(col);
        p.setTextAlign(al);
        c.drawText(s, x, y, p);
    }

    private void hit(int id, float l, float t, float rr, float b) {
        if (hn >= hr.length) return;
        hid[hn] = id;
        hr[hn].set(l, t, rr, b);
        hn++;
    }

    private int find(float x, float y) {
        float lx = (x - ox) / u, ly = (y - oy) / u;
        for (int i = hn - 1; i >= 0; i--) if (hr[i].contains(lx, ly)) return hid[i];
        return -1;
    }

    private final Runnable repeat = new Runnable() {
        @Override
        public void run() {
            if (down == B_LDN || down == B_LUP || down == B_RDN || down == B_RUP) {
                press(down);
                postDelayed(this, 350);
            }
        }
    };

    /** Bu dokunma alt şeritte mi (kaydırma ile karışmasın). */
    boolean inControls(float y) {
        return y > oy + 600 * u;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down = find(e.getX(), e.getY());
                if (down >= 0) {
                    if (down != B_BACK) press(down);
                    if (down == B_LDN || down == B_LUP || down == B_RDN || down == B_RUP) postDelayed(repeat, 600);
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (down == B_BACK && find(e.getX(), e.getY()) == B_BACK) act.back();
                // fall through
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(repeat);
                down = -1;
                invalidate();
                return true;
        }
        return true;
    }

    private void press(int id) {
        switch (id) {
            case B_POWER: act.power(); break;
            case B_LDN: act.send(Climate.L_DOWN); break;
            case B_LUP: act.send(Climate.L_UP); break;
            case B_RDN: act.send(Climate.R_DOWN); break;
            case B_RUP: act.send(Climate.R_UP); break;
            case B_AUTO: act.send(Climate.AUTO); break;
            case B_AC: act.send(Climate.AC); break;
            case B_REC: act.send(Climate.RECIRC); break;
            case B_DEF: act.send(Climate.FRONT_DEFOG); break;
            default:
                if (id >= B_FAN + 1 && id <= B_FAN + Climate.FAN_MAX) act.fan(id - B_FAN);
                else if (id >= B_MODE && id < B_MODE + 4) act.mode(id - B_MODE);
        }
    }
}
