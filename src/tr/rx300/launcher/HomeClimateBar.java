package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * Ana ekranın altındaki simetrik Liquid Glass klima çubuğu:
 * Sol: Güç (⏻) · Sürücü Sıcaklığı [⌄|⌃]
 * Orta: Klima Sayfası (fan ikonu) · Fan [− ▮▮▮▮▮ +] · AUTO
 * Sağ: Yolcu Sıcaklığı [⌄|⌃] · Derece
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
    {
        UfukFont.tnum(p);
    }
    private final RectF[] hit = new RectF[9];
    private final RectF br = new RectF(), fr = new RectF(), tmpBar = new RectF(), cp = new RectF(), powerArc = new RectF();
    private final Path blade = new Path();
    private final Typeface lightTf = UfukFont.light();
    private int down = -1;
    private Climate.State st;
    private float d;
    private boolean extreme;

    void setExtreme(boolean on) {
        if (extreme == on) return;
        extreme = on;
        invalidate();
    }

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
        if (w == 0 || h == 0) return;
        boolean run = on();

        br.set(0, 0, w, h - 4 * d);
        if (!extreme) {
            Theme.glass(c, p, br, Theme.R_PILL * d, d, false);
        } else {
            // Extreme (Kinetic Monolith): tamamen kutusuz, harita alttan görünür + parlak camgöbeği ufuk çizgisi
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x3322D3EE);
            c.drawRect(br.left + 8 * d, h - 6 * d, br.right - 8 * d, h, p);
            p.setColor(0xEE22D3EE);
            c.drawRect(br.left + 8 * d, h - 3 * d, br.right - 8 * d, h - 0.5f * d, p);
        }
        p.setStyle(Paint.Style.FILL);

        float pad = 14 * d;
        float y0 = br.top + 13 * d, y1 = br.bottom - 13 * d, ch = y1 - y0;
        float rad = ch * 0.5f;
        float right = br.right - pad;
        float x = br.left + pad;

        // 1. GÜÇ (⏻) — kompakt dairesel/hap buton, tek tasarım dili
        float pwSize = ch;
        hit[B_POWER].set(x, y0, x + pwSize, y1);
        RectF pw = hit[B_POWER];
        boolean pwDown = down == B_POWER;
        if (!extreme) {
            pill(c, pw, rad,
                    pwDown ? (run ? 0x5534D399 : 0x44EF4444) : (run ? 0x2834D399 : 0x16FFFFFF),
                    run ? 0xAA34D399 : 0x66EF4444);
        }
        float pcx = pw.centerX(), pcy = pw.centerY() + 1f * d, pr = ch * 0.25f;
        powerArc.set(pcx - pr, pcy - pr, pcx + pr, pcy + pr);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.6f * d);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(run ? 0xFF6EE7B7 : 0xFFF87171);
        c.drawArc(powerArc, -55f, 290f, false, p);
        c.drawLine(pcx, pcy - pr * 1.15f, pcx, pcy - pr * 0.1f, p);
        p.setStyle(Paint.Style.FILL);
        x = pw.right + 16 * d;

        // 2. SOL BÖLGE: Sürücü sıcaklığı + kapsül
        float tempW = 86 * d, capW = 122 * d, tGap = 6 * d;
        float tSz = extreme ? 34 : 28;
        int tCol = run ? (extreme ? 0xFF67E8F9 : 0xFFF3F6FA) : 0xFF5A6474;
        text(c, temp(st == null ? -1 : st.tempL), x, (y0 + y1) * 0.5f, tSz, extreme && run, tCol, Paint.Align.LEFT);
        x += tempW + tGap;
        capsule(c, x, y0, x + capW, y1, B_LDN, B_LUP, run);
        float leftEnd = x + capW;

        // 3. SAĞ BÖLGE: Yolcu kapsülü + sıcaklığı (simetrik ayna)
        float rx = right;
        text(c, temp(st == null ? -1 : st.tempR), rx, (y0 + y1) * 0.5f, tSz, extreme && run, tCol, Paint.Align.RIGHT);
        rx -= tempW + tGap;
        capsule(c, rx - capW, y0, rx, y1, B_RDN, B_RUP, run);
        float rightStart = rx - capW;

        // 4. ORTA GRUP (tam ortalanmış): Klima ikonu + Fan [− ▮▮▮▮▮ +] + AUTO
        float klW = ch, fanW = 204 * d, autoW = 84 * d, cGap = 12 * d;
        float centerW = klW + cGap + fanW + cGap + autoW;
        float minGap = 10 * d;
        float cx0 = (w - centerW) * 0.5f;
        if (cx0 < leftEnd + minGap) cx0 = leftEnd + minGap;
        if (cx0 + centerW > rightStart - minGap) cx0 = rightStart - minGap - centerW;
        if (cx0 < leftEnd + 4 * d) cx0 = leftEnd + 4 * d;

        // Klima sayfası butonu (sade Liquid Glass hap, anlamsız gradient yok)
        hit[B_PAGE].set(cx0, y0, cx0 + klW, y1);
        RectF kl = hit[B_PAGE];
        if (!extreme) {
            pill(c, kl, rad, down == B_PAGE ? 0x33FFFFFF : 0x16FFFFFF, down == B_PAGE ? 0x66FFFFFF : 0x2EFFFFFF);
        }
        fan(c, kl.centerX(), kl.centerY(), ch * 0.30f, run ? (extreme ? 0xFF67E8F9 : 0xFFF3F6FA) : 0xFF8A93A3);

        // Fan hız çubuğu
        float fx0 = kl.right + cGap;
        fr.set(fx0, y0, fx0 + fanW, y1);
        if (!extreme) pill(c, fr, rad, 0x14FFFFFF, 0x26FFFFFF);
        float bw = ch * 0.86f;
        hit[B_FDN].set(fr.left, fr.top, fr.left + bw, fr.bottom);
        hit[B_FUP].set(fr.right - bw, fr.top, fr.right, fr.bottom);
        for (int i = 0; i < 2; i++) {
            RectF r = i == 0 ? hit[B_FDN] : hit[B_FUP];
            if (down == (i == 0 ? B_FDN : B_FUP)) {
                p.setColor(0x385CB8FF);
                c.drawRoundRect(r, rad, rad, p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.6f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(run ? 0xFFE6ECF4 : 0xFF5A6474);
            c.drawLine(r.centerX() - 7 * d, r.centerY(), r.centerX() + 7 * d, r.centerY(), p);
            if (i == 1) c.drawLine(r.centerX(), r.centerY() - 7 * d, r.centerX(), r.centerY() + 7 * d, p);
            p.setStyle(Paint.Style.FILL);
        }
        float bx0 = fr.left + bw + 4 * d, bx1 = fr.right - bw - 4 * d, step = (bx1 - bx0) / 5f;
        int lv = run ? fanLevel() : 0;
        float baseBottom = fr.centerY() + ch * 0.24f;
        for (int i = 0; i < 5; i++) {
            float bh = ch * (0.20f + 0.08f * i);
            float bx = bx0 + i * step + step * 0.22f;
            p.setColor(i < lv ? 0xFF67E8F9 : 0x2EFFFFFF);
            tmpBar.set(bx, baseBottom - bh, bx + step * 0.56f, baseBottom);
            c.drawRoundRect(tmpBar, 2 * d, 2 * d, p);
        }

        // AUTO
        float ax0 = fr.right + cGap;
        hit[B_AUTO].set(ax0, y0, ax0 + autoW, y1);
        boolean au = run && st.auto;
        if (!extreme) {
            pill(c, hit[B_AUTO], rad,
                    down == B_AUTO ? 0x4438BDF8 : (au ? 0x2E38BDF8 : 0x14FFFFFF),
                    au || down == B_AUTO ? 0xAA38BDF8 : 0x26FFFFFF);
        }
        text(c, "AUTO", hit[B_AUTO].centerX(), hit[B_AUTO].centerY(), 14, au, au ? (extreme ? 0xFF67E8F9 : 0xFFE0F2FE) : 0xFF94A3B8, Paint.Align.CENTER);
    }

    private void pill(Canvas c, RectF r, float rad, int fillCol, int strokeCol) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(fillCol);
        c.drawRoundRect(r, rad, rad, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, d));
        p.setColor(strokeCol);
        c.drawRoundRect(r, rad, rad, p);
        p.setStyle(Paint.Style.FILL);
    }

    private int fanLevel() {
        return st == null ? 0 : Math.max(0, Math.min(Climate.FAN_MAX, st.fan));
    }

    private static String temp(int raw) {
        float t = ClimateArt.tempOf(raw);
        return ClimateArt.tempText(t);
    }

    private void text(Canvas c, String s, float x, float cy, float sz, boolean bold, int col, Paint.Align al) {
        p.setTypeface(bold ? Theme.bold() : lightTf);
        p.setTextSize(sz * d);
        p.setTextAlign(al);
        p.setColor(col);
        c.drawText(s, x, cy + sz * d * 0.35f, p);
    }

    /** Dört kanatlı fan simgesi. */
    private void fan(Canvas c, float x, float y, float r, int col) {
        p.setColor(col);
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
        p.setColor(0xFF141B26);
        c.drawCircle(x, y, r * 0.18f, p);
    }

    private void capsule(Canvas c, float l, float t, float r, float b, int idDn, int idUp, boolean run) {
        cp.set(l, t, r, b);
        float rr = cp.height() * 0.5f;
        boolean pd = down == idDn, pu = down == idUp;
        if (!extreme) {
            pill(c, cp, rr, 0x14FFFFFF, 0x26FFFFFF);
        }
        hit[idDn].set(l, t, cp.centerX(), b);
        hit[idUp].set(cp.centerX(), t, r, b);
        if (pd) {
            p.setColor(0x3860A5FA);
            c.drawRoundRect(hit[idDn], rr, rr, p);
        } else if (pu) {
            p.setColor(0x38FB923C);
            c.drawRoundRect(hit[idUp], rr, rr, p);
        }
        if (!extreme) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, d));
            p.setColor(0x26FFFFFF);
            c.drawLine(cp.centerX(), cp.top + cp.height() * 0.28f, cp.centerX(), cp.bottom - cp.height() * 0.28f, p);
        }
        chevron(c, (l + cp.centerX()) * 0.5f, cp.centerY(), 8.5f * d, false, pd ? 0xFFCDEBFF : run ? 0xFF93C5FD : 0xFF5A6474);
        chevron(c, (cp.centerX() + r) * 0.5f, cp.centerY(), 8.5f * d, true, pu ? 0xFFFFD2A8 : run ? 0xFFFDBA74 : 0xFF5A6474);
        p.setStyle(Paint.Style.FILL);
    }

    private void chevron(Canvas c, float x, float y, float s, boolean up, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.6f * d);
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
