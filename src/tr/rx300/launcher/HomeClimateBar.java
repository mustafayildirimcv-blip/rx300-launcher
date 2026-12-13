package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * Ana ekranın altındaki ince klima çubuğu (soldan sağa):
 * KAPAT (kırmızı) · KLİMA (klima sayfasını açar; klima açıkken fanı döner) · sürücü sıcaklığı ˅ ˄ · fan − ▮▮▮ + · AUTO · ˅ ˄ yolcu sıcaklığı.
 */
final class HomeClimateBar extends View {
    interface Actions {
        void send(int climateCmd);

        void powerOn();

        void openClimate();
    }

    static final int B_POWER = 0, B_PAGE = 1, B_LDN = 2, B_LUP = 3, B_FDN = 4, B_FUP = 5, B_AUTO = 6, B_RDN = 7, B_RUP = 8;
    private final Actions act;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF[] hit = new RectF[9];
    private final RectF br = new RectF(), fr = new RectF(), tmpBar = new RectF(), cp = new RectF(), powerArc = new RectF();
    private LinearGradient klShader;
    private float klL, klT, klR, klB;
    private boolean klPressed;
    private final LinearGradient[] capShader = new LinearGradient[2];
    private final float[] capL = new float[2], capR = new float[2];
    private final int[] capState = {-1, -1};
    private static final float[] GRAD_POS = {0f, 0.5f, 1f};
    private int down = -1;
    private Climate.State st;
    private float d;

    HomeClimateBar(Context c, Actions a) {
        super(c);
        act = a;
        for (int i = 0; i < hit.length; i++) hit[i] = new RectF();
        d = c.getResources().getDisplayMetrics().density;
    }

    void update(Climate.State s) {
        st = s;
        invalidate();
    }

    private boolean on() {
        return st != null && st.valid && st.power;
    }

    private static int alpha(int c, int a) {
        return (Math.max(0, Math.min(255, a)) << 24) | (c & 0xFFFFFF);
    }

    @Override
    protected void onDraw(Canvas c) {
        d = getResources().getDisplayMetrics().density;
        int w = getWidth(), h = getHeight();
        boolean run = on();
        // Tasarım 2: yüzen cam dock (kenar boşluğunu yerleşim veriyor)
        br.set(0, 0, w, h - 4 * d);
        Theme.glass(c, p, br, Theme.R_PILL * d, d, false);
        p.setStyle(Paint.Style.FILL);
        float y0 = br.top + 12 * d, y1 = br.bottom - 12 * d, x = br.left + 12 * d, ch = y1 - y0;
        // GÜÇ (On/Off ikonu, kompakt ve belirgin)
        hit[B_POWER].set(x, y0, x + 64 * d, y1);
        RectF pw = hit[B_POWER];
        p.setColor(down == B_POWER ? (run ? 0xFF15803D : 0xFF991B1B) : (run ? 0xFF16A34A : 0x2ADC2626));
        c.drawRoundRect(pw, 16 * d, 16 * d, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * d);
        p.setColor(run ? 0xFF4ADE80 : 0xFFEF4444);
        c.drawRoundRect(pw, 16 * d, 16 * d, p);
        float pcx = pw.centerX(), pcy = pw.centerY() + 1f * d, pr = ch * 0.27f;
        powerArc.set(pcx - pr, pcy - pr, pcx + pr, pcy + pr);
        p.setStrokeWidth(3.2f * d);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(run ? 0xFFFFFFFF : 0xFFFCA5A5);
        c.drawArc(powerArc, -55f, 290f, false, p);
        c.drawLine(pcx, pcy - pr * 1.15f, pcx, pcy - pr * 0.1f, p);
        p.setStyle(Paint.Style.FILL);
        x = pw.right + 10 * d;
        // KLİMA: buzdan sıcağa geçen zemin + dönen fan ikonu (yazısız)
        hit[B_PAGE].set(x, y0, x + 72 * d, y1);
        RectF kl = hit[B_PAGE];
        boolean kp = down == B_PAGE;
        if (klShader == null || klPressed != kp || klL != kl.left || klT != kl.top || klR != kl.right || klB != kl.bottom) {
            klL = kl.left; klT = kl.top; klR = kl.right; klB = kl.bottom; klPressed = kp;
            klShader = new LinearGradient(klL, klT, klR, klB,
                    new int[]{alpha(0xFF2E86FF, kp ? 200 : 120), alpha(0xFF6A5CFF, kp ? 170 : 80), alpha(0xFFFF8A4C, kp ? 200 : 110)},
                    GRAD_POS, Shader.TileMode.CLAMP);
        }
        p.setShader(klShader);
        c.drawRoundRect(kl, 16 * d, 16 * d, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d);
        p.setColor(0x40FFFFFF);
        c.drawRoundRect(kl, 16 * d, 16 * d, p);
        p.setStyle(Paint.Style.FILL);
        fan(c, kl.centerX(), kl.centerY(), ch * 0.34f);
        x = kl.right + 22 * d;
        // sürücü sıcaklığı
        float right = br.right - 12 * d;
        float tempW = 96 * d, capW = 132 * d, fanW = 230 * d, autoW = 96 * d;
        float rest = right - x;
        float used = 2 * tempW + 2 * capW + fanW + autoW;
        float gap = Math.max(8 * d, (rest - used) / 6f);
        text(c, temp(st == null ? -1 : st.tempL), x, (y0 + y1) / 2, 30, false, run ? 0xFFF3F6FA : 0xFF5A6474, Paint.Align.LEFT);
        x += tempW + gap * 0.3f;
        capsule(c, x, y0, x + capW, y1, B_LDN, B_LUP, run);
        x += capW + gap;
        // fan
        fr.set(x, y0, x + fanW, y1);
        p.setColor(0x10FFFFFF);
        c.drawRoundRect(fr, 16 * d, 16 * d, p);
        float bw = ch * 0.85f;
        hit[B_FDN].set(fr.left, fr.top, fr.left + bw, fr.bottom);
        hit[B_FUP].set(fr.right - bw, fr.top, fr.right, fr.bottom);
        for (int i = 0; i < 2; i++) {
            RectF r = i == 0 ? hit[B_FDN] : hit[B_FUP];
            if (down == (i == 0 ? B_FDN : B_FUP)) {
                p.setColor(alpha(0xFF5CB8FF, 110));
                c.drawRoundRect(r, 16 * d, 16 * d, p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(run ? 0xFFE6ECF4 : 0xFF5A6474);
            c.drawLine(r.centerX() - 8 * d, r.centerY(), r.centerX() + 8 * d, r.centerY(), p);
            if (i == 1) c.drawLine(r.centerX(), r.centerY() - 8 * d, r.centerX(), r.centerY() + 8 * d, p);
            p.setStyle(Paint.Style.FILL);
        }
        float bx0 = fr.left + bw, bx1 = fr.right - bw, step = (bx1 - bx0) / 5f;
        int lv = run ? fanLevel() : 0;
        for (int i = 0; i < 5; i++) {
            float bh = ch * (0.2f + 0.1f * i), bx = bx0 + i * step + step * 0.25f;
            p.setColor(i < lv ? 0xFF7CC8FF : 0x30FFFFFF);
            tmpBar.set(bx, fr.centerY() + ch * 0.28f - bh, bx + step * 0.5f, fr.centerY() + ch * 0.28f);
            c.drawRoundRect(tmpBar, 2 * d, 2 * d, p);
        }
        x += fanW + gap;
        // AUTO
        hit[B_AUTO].set(x, y0, x + autoW, y1);
        boolean au = run && st.auto;
        if (au || down == B_AUTO) {
            p.setColor(alpha(0xFF5CB8FF, down == B_AUTO ? 110 : 50));
            c.drawRoundRect(hit[B_AUTO], 16 * d, 16 * d, p);
        } else {
            p.setColor(0x10FFFFFF);
            c.drawRoundRect(hit[B_AUTO], 16 * d, 16 * d, p);
        }
        text(c, "AUTO", hit[B_AUTO].centerX(), hit[B_AUTO].centerY(), 15, au, au ? 0xFFEAF5FF : 0xFF8A93A3, Paint.Align.CENTER);
        x += autoW + gap;
        // yolcu
        capsule(c, x, y0, x + capW, y1, B_RDN, B_RUP, run);
        text(c, temp(st == null ? -1 : st.tempR), right, (y0 + y1) / 2, 30, false, run ? 0xFFF3F6FA : 0xFF5A6474, Paint.Align.RIGHT);
    }

    private int fanLevel() {
        return st == null ? 0 : Math.max(0, Math.min(Climate.FAN_MAX, st.fan));
    }

    private static String temp(int raw) {
        float t = ClimateArt.tempOf(raw);
        return ClimateArt.tempText(t);
    }

    private void text(Canvas c, String s, float x, float cy, float sz, boolean bold, int col, Paint.Align al) {
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.create("sans-serif-light", Typeface.NORMAL));
        p.setTextSize(sz * d);
        p.setTextAlign(al);
        p.setColor(col);
        c.drawText(s, x, cy + sz * d * 0.36f, p);
    }

    private final android.graphics.Path blade = new android.graphics.Path();

    /** Dört kanatlı fan simgesi (sabit). */
    private void fan(Canvas c, float x, float y, float r) {
        p.setColor(0xFFFFFFFF);
        blade.reset();
        blade.moveTo(x, y);
        blade.cubicTo(x + r * 0.15f, y - r * 0.9f, x + r * 0.85f, y - r * 0.85f, x + r * 0.55f, y - r * 0.15f);
        blade.close();
        for (int i = 0; i < 4; i++) {
            c.save();
            c.rotate(i * 90 + 20, x, y);
            c.drawPath(blade, p);
            c.restore();
        }
        p.setColor(0xFF1B2A44);
        c.drawCircle(x, y, r * 0.18f, p);
    }

    private void capsule(Canvas c, float l, float t, float r, float b, int idDn, int idUp, boolean run) {
        cp.set(l, t, r, b);
        float rr = cp.height() / 2;
        boolean pd = down == idDn, pu = down == idUp;
        int slot = idDn == B_LDN ? 0 : 1;
        int stKey = (pd ? 1 : 0) | (pu ? 2 : 0);
        if (capShader[slot] == null || capState[slot] != stKey || capL[slot] != l || capR[slot] != r) {
            capL[slot] = l; capR[slot] = r; capState[slot] = stKey;
            capShader[slot] = new LinearGradient(l, 0, r, 0,
                    new int[]{alpha(0xFF4C9BFF, pd ? 150 : 34), 0x0EFFFFFF, alpha(0xFFFF8A4C, pu ? 150 : 34)},
                    GRAD_POS, Shader.TileMode.CLAMP);
        }
        p.setShader(capShader[slot]);
        c.drawRoundRect(cp, rr, rr, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d);
        p.setColor(0x1FFFFFFF);
        c.drawRoundRect(cp, rr, rr, p);
        c.drawLine(cp.centerX(), cp.top + cp.height() * 0.28f, cp.centerX(), cp.bottom - cp.height() * 0.28f, p);
        hit[idDn].set(l, t, cp.centerX(), b);
        hit[idUp].set(cp.centerX(), t, r, b);
        chevron(c, (l + cp.centerX()) / 2, cp.centerY(), 10 * d, false, pd ? 0xFFCDEBFF : run ? 0xFF9FD4FF : 0xFF5A6474);
        chevron(c, (cp.centerX() + r) / 2, cp.centerY(), 10 * d, true, pu ? 0xFFFFD2A8 : run ? 0xFFFFC08A : 0xFF5A6474);
        p.setStyle(Paint.Style.FILL);
    }

    private void chevron(Canvas c, float x, float y, float s, boolean up, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3 * d);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(col);
        float k = up ? -1 : 1;
        c.drawLine(x - s, y - k * s * 0.5f, x, y + k * s * 0.5f, p);
        c.drawLine(x, y + k * s * 0.5f, x + s, y - k * s * 0.5f, p);
        p.setStyle(Paint.Style.FILL);
    }

    // ------------------------------------------------------------ dokunma
    private final Runnable repeat = new Runnable() {
        @Override
        public void run() {
            if (down < 0) return;
            press(down);
            postDelayed(this, 350);
        }
    };

    private void press(int id) {
        switch (id) {
            case B_POWER:
                if (on()) act.send(Climate.POWER);
                else act.powerOn();                 // AÇ: fan 2 ile başlar
                break;
            case B_PAGE: act.openClimate(); break;
            case B_LDN: act.send(Climate.L_DOWN); break;
            case B_LUP: act.send(Climate.L_UP); break;
            case B_RDN: act.send(Climate.R_DOWN); break;
            case B_RUP: act.send(Climate.R_UP); break;
            case B_FDN: act.send(Climate.FAN_DOWN); break;
            case B_FUP: act.send(Climate.FAN_UP); break;
            case B_AUTO: act.send(Climate.AUTO); break;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                for (int i = 0; i < hit.length; i++) {
                    RectF r = hit[i];
                    if (r.width() > 0 && x >= r.left - 4 * d && x <= r.right + 4 * d && y >= r.top - 10 * d && y <= r.bottom + 10 * d) {
                        down = i;
                        if (i != B_PAGE) press(i);
                        if (i >= B_LDN && i != B_AUTO) postDelayed(repeat, 600);
                        invalidate();
                        return true;
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (down == B_PAGE) press(B_PAGE);
            case MotionEvent.ACTION_CANCEL:
                down = -1;
                removeCallbacks(repeat);
                invalidate();
                return true;
        }
        return true;
    }
}
