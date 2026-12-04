package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Marjinal tasarımın ortak parçaları ve alt klima konsolu.
 * Grafit zemin, kırık beyaz yazı, tek vurgu: sinyal turuncusu.
 */
final class Console extends LinearLayout {

    static final int BG = 0xFF181715;
    static final int PANEL = 0xFF211F1D;
    static final int PANEL_DOWN = 0xFF2E2B28;
    static final int RULE = 0xFF423F3A;
    static final int TXT = 0xFFEAE5DA;
    static final int DIM = 0xFF8A857C;
    static final int ORG = 0xFFFF5C1C;
    static final int OFF = 0xFF3A3733;
    static final int FAN_MAX = 5;

    static Typeface cond() {
        return Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    }

    static Typeface condLight() {
        return Typeface.create("sans-serif-condensed-light", Typeface.NORMAL);
    }

    static Typeface condBold() {
        return Typeface.create("sans-serif-condensed", Typeface.BOLD);
    }

    static Typeface mono() {
        return Typeface.MONOSPACE;
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView label(Context c, String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        return t;
    }

    static View rule(Context c, boolean vertical) {
        View v = new View(c);
        v.setBackgroundColor(RULE);
        v.setLayoutParams(vertical ? new LayoutParams(Math.max(1, dp(c, 1)), LayoutParams.MATCH_PARENT)
                : new LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1))));
        return v;
    }

    /** Köşeli fiziksel tuş: koyu panel, ince kenar, altta taban gölgesi. */
    static Drawable keyBg(Context c) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, keyLayer(c, PANEL_DOWN));
        s.addState(new int[]{}, keyLayer(c, PANEL));
        return s;
    }

    private static Drawable keyLayer(Context c, int fill) {
        GradientDrawable shadow = new GradientDrawable();
        shadow.setColor(0xFF0E0E0D);
        GradientDrawable face = new GradientDrawable();
        face.setColor(fill);
        face.setStroke(Math.max(1, dp(c, 1)), RULE);
        LayerDrawable l = new LayerDrawable(new Drawable[]{shadow, face});
        l.setLayerInset(1, 0, 0, 0, dp(c, 3));
        return l;
    }

    /** Sadece kenarlı kare tuş (+ / −). */
    static Drawable outlineBg(Context c, int stroke) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(PANEL_DOWN);
        dn.setStroke(Math.max(1, dp(c, 1)), stroke);
        GradientDrawable nm = new GradientDrawable();
        nm.setColor(0x00000000);
        nm.setStroke(Math.max(1, dp(c, 1)), stroke);
        s.addState(new int[]{android.R.attr.state_pressed}, dn);
        s.addState(new int[]{}, nm);
        return s;
    }

    static TextView stepKey(Context c, String s, OnClickListener l) {
        TextView t = label(c, s, 28, TXT, Typeface.create("sans-serif-light", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setBackground(outlineBg(c, RULE));
        t.setOnClickListener(l);
        return t;
    }

    /** LED'li tuş. */
    static final class LedKey extends TextView {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean on;

        LedKey(Context c, String text) {
            super(c);
            setText(text);
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            setTypeface(condBold());
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(c, 30), 0, dp(c, 8), dp(c, 3));
            setSingleLine(true);
            setBackground(keyBg(c));
            set(false);
        }

        void set(boolean v) {
            on = v;
            setTextColor(on ? TXT : DIM);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            p.setColor(on ? ORG : OFF);
            float r = dp(getContext(), 4);
            c.drawCircle(dp(getContext(), 15), (getHeight() - dp(getContext(), 3)) / 2f, r, p);
        }
    }

    /** Sıcaklığa göre renk: 16° buz mavisi → 22° kırık beyaz → 30° kırmızı. */
    static int tempColor(float c) {
        int cold = 0xFF5EC8F2, mid = 0xFFEAE5DA, hot = 0xFFE5392B;
        if (c <= 16) return cold;
        if (c >= 30) return hot;
        if (c < 22) return mix(cold, mid, (c - 16) / 6f);
        return mix(mid, hot, (c - 22) / 8f);
    }

    static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** Çevrilebilen sıcaklık düğmesi. Parmakla döndürülür, bırakınca klimaya adım adım gönderilir. */
    static final class Dial extends View {
        interface OnSet {
            void onSet(float target);
        }

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF r = new android.graphics.RectF();
        private float value = -1;      // klimadan gelen °C
        private float drag = -1;       // sürüklerken gösterilen hedef
        private String special;        // LO / HI / --
        private boolean on;
        private OnSet onSet;

        Dial(Context c) {
            super(c);
        }

        void setOnSet(OnSet l) {
            onSet = l;
        }

        void set(float v, String sp, boolean power) {
            value = v;
            special = sp;
            on = power;
            invalidate();
        }

        private float shown() {
            return drag >= 0 ? drag : value;
        }

        private static final float START = 135f, SWEEP = 270f;

        @Override
        protected void onDraw(Canvas c) {
            float size = Math.min(getWidth(), getHeight());
            float cx = getWidth() / 2f, cy = getHeight() / 2f + dp(getContext(), 4);
            float sw = dp(getContext(), 7);
            float rad = size / 2f - sw;
            r.set(cx - rad, cy - rad, cx + rad, cy + rad);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.BUTT);
            // taban halka
            p.setStrokeWidth(sw);
            p.setColor(OFF);
            c.drawArc(r, START, SWEEP, false, p);
            // ince ölçek çizgileri
            p.setStrokeWidth(Math.max(1, dp(getContext(), 1)));
            for (int k = 0; k <= 14; k++) {
                double a = Math.toRadians(START + SWEEP * k / 14f);
                float r1 = rad - sw / 2 - dp(getContext(), 4), r2 = r1 - (k % 2 == 0 ? dp(getContext(), 8) : dp(getContext(), 4));
                p.setColor(k % 2 == 0 ? 0xFF6E6A62 : RULE);
                c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, p);
            }
            float v = shown();
            int col = on && v >= 16 ? tempColor(v) : DIM;
            if (v >= 16 && v <= 30) {
                float frac = (v - 16) / 14f;
                // dolu yay: her parça kendi sıcaklığının renginde
                p.setStrokeWidth(sw);
                int n = Math.max(1, (int) (frac * 28));
                for (int i = 0; i < n; i++) {
                    float a0 = START + SWEEP * frac * i / n, a1 = SWEEP * frac / n + 0.6f;
                    p.setColor(on ? tempColor(16 + 14 * frac * (i + 1) / n) : 0xFF55514B);
                    c.drawArc(r, a0, a1, false, p);
                }
                // tutamak
                double a = Math.toRadians(START + SWEEP * frac);
                p.setStyle(Paint.Style.FILL);
                p.setColor(on ? col : DIM);
                c.drawCircle(cx + (float) Math.cos(a) * rad, cy + (float) Math.sin(a) * rad, sw * 0.95f, p);
                p.setColor(BG);
                c.drawCircle(cx + (float) Math.cos(a) * rad, cy + (float) Math.sin(a) * rad, sw * 0.4f, p);
            }
            // ortadaki değer
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(condLight());
            p.setColor(on ? (drag >= 0 ? ORG : TXT) : DIM);
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 34, getResources().getDisplayMetrics()));
            String txt = special != null && drag < 0 ? special : String.format(Locale.US, "%.1f", v);
            c.drawText(txt, cx, cy + dp(getContext(), 11), p);
            p.setTypeface(mono());
            p.setColor(DIM);
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10, getResources().getDisplayMetrics()));
            c.drawText("°C", cx, cy + dp(getContext(), 30), p);
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            if (value < 16 && special == null) return false;
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            double ang = Math.toDegrees(Math.atan2(e.getY() - cy, e.getX() - cx));
            double rel = ang - START;
            while (rel < 0) rel += 360;
            if (rel > SWEEP) rel = rel > SWEEP + (360 - SWEEP) / 2 ? 0 : SWEEP;
            float t = 16 + 14 * (float) (rel / SWEEP);
            t = Math.round(t * 2) / 2f;
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                case android.view.MotionEvent.ACTION_MOVE:
                    drag = t;
                    invalidate();
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                    float target = drag;
                    drag = -1;
                    invalidate();
                    if (onSet != null && target >= 16) onSet.onSet(target);
                    return true;
                case android.view.MotionEvent.ACTION_CANCEL:
                    drag = -1;
                    invalidate();
                    return true;
            }
            return false;
        }
    }

    /** 16–30° cetveli ve turuncu üçgen işaretçi. */
    static final class Ruler extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float value = -1;   // °C

        Ruler(Context c) {
            super(c);
        }

        void set(float v) {
            value = v;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), base = dp(getContext(), 14);
            p.setStrokeWidth(Math.max(1, dp(getContext(), 1)));
            for (int k = 0; k <= 28; k++) {
                float x = 1 + (w - 2) * k / 28f;
                boolean major = k % 4 == 0;
                p.setColor(major ? 0xFF6E6A62 : RULE);
                c.drawLine(x, base - (major ? dp(getContext(), 12) : dp(getContext(), 6)), x, base, p);
            }
            p.setColor(DIM);
            p.setTypeface(mono());
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11, getResources().getDisplayMetrics()));
            float ty = getHeight() - dp(getContext(), 1);
            p.setTextAlign(Paint.Align.LEFT);
            c.drawText("16", 0, ty, p);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText("30", w, ty, p);
            if (value >= 16 && value <= 30) {
                float x = 1 + (w - 2) * (value - 16) / 14f;
                p.setColor(ORG);
                android.graphics.Path tri = new android.graphics.Path();
                float s = dp(getContext(), 7);
                tri.moveTo(x, base + dp(getContext(), 2));
                tri.lineTo(x - s, base + dp(getContext(), 12));
                tri.lineTo(x + s, base + dp(getContext(), 12));
                tri.close();
                c.drawPath(tri, p);
            }
        }
    }

    /** Fan kademeleri: dolu turuncu kareler. */
    static final class FanCells extends View {
        private final Paint p = new Paint();
        private int level;

        FanCells(Context c) {
            super(c);
        }

        void set(int l) {
            level = Math.max(0, Math.min(FAN_MAX, l));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float gap = dp(getContext(), 6);
            float s = Math.min(getHeight(), (getWidth() - gap * (FAN_MAX - 1)) / FAN_MAX);
            float y = (getHeight() - s) / 2f;
            for (int i = 0; i < FAN_MAX; i++) {
                p.setColor(i < level ? ORG : OFF);
                float x = i * (s + gap);
                c.drawRect(x, y, x + s, y + s, p);
            }
        }
    }

    // ------------------------------------------------------------------ alt konsol

    private Climate climate;
    private final TextView fanText;
    private final Dial dialL, dialR;
    private int rawL = -1, rawR = -1;
    private final android.os.Handler stepH = new android.os.Handler();
    private final FanCells fan;
    private final LedKey auto, ac, recirc, front, rear, power;
    private boolean powerOn;

    Console(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        setPadding(0, dp(c, 10), 0, 0);

        dialL = new Dial(c);
        dialR = new Dial(c);
        dialL.setOnSet(new Dial.OnSet() {
            @Override
            public void onSet(float target) {
                stepTo(true, target);
            }
        });
        dialR.setOnSet(new Dial.OnSet() {
            @Override
            public void onSet(float target) {
                stepTo(false, target);
            }
        });
        addView(tempBlock(c, "SÜRÜCÜ", dialL, Climate.L_UP, Climate.L_DOWN), new LayoutParams(0, LayoutParams.MATCH_PARENT, 310));
        addDivider(c);

        // orta: fan + tuşlar
        LinearLayout mid = new LinearLayout(c);
        mid.setOrientation(VERTICAL);
        mid.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        mid.addView(label(c, "FAN", 12, DIM, mono()));
        LinearLayout fanRow = new LinearLayout(c);
        fanRow.setGravity(Gravity.CENTER_VERTICAL);
        fan = new FanCells(c);
        fanRow.addView(fan, new LayoutParams(dp(c, 5 * 30 + 4 * 6), dp(c, 30)));
        fanText = label(c, "0/5", 13, TXT, mono());
        LayoutParams ft = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        ft.leftMargin = dp(c, 10);
        fanRow.addView(fanText, ft);
        fanRow.addView(stepKey(c, "−", cmd(Climate.FAN_DOWN)), new LayoutParams(dp(c, 44), dp(c, 38)));
        LayoutParams pl = new LayoutParams(dp(c, 44), dp(c, 38));
        pl.leftMargin = dp(c, 6);
        fanRow.addView(stepKey(c, "+", cmd(Climate.FAN_UP)), pl);
        LayoutParams fr = new LayoutParams(LayoutParams.MATCH_PARENT, dp(c, 40));
        fr.topMargin = dp(c, 6);
        mid.addView(fanRow, fr);

        auto = key(c, "AUTO", Climate.AUTO);
        ac = key(c, "A/C", Climate.AC);
        recirc = key(c, "İÇ HAVA", Climate.RECIRC);
        front = key(c, "ÖN CAM", Climate.FRONT_DEFOG);
        rear = key(c, "ARKA", Climate.REAR_DEFOG);
        power = new LedKey(c, "KAPAT");
        power.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                // Kapalıyken AUTO klimayı açar; açıkken güç tuşu kapatır.
                send(powerOn ? Climate.POWER : Climate.AUTO);
            }
        });
        LedKey[][] grid = {{auto, ac, recirc}, {front, rear, power}};
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(c);
            for (int k = 0; k < 3; k++) {
                LayoutParams kp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
                if (k > 0) kp.leftMargin = dp(c, 8);
                row.addView(grid[r][k], kp);
            }
            LayoutParams rp = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
            rp.topMargin = dp(c, r == 0 ? 14 : 8);
            mid.addView(row, rp);
        }
        LayoutParams mp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 400);
        mp.bottomMargin = dp(c, 14);
        addView(mid, mp);
        addDivider(c);

        LinearLayout right = tempBlock(c, "YOLCU", dialR, Climate.R_UP, Climate.R_DOWN);
        right.setPadding(dp(c, 18), 0, 0, 0);
        addView(right, new LayoutParams(0, LayoutParams.MATCH_PARENT, 310));
        update(null);
    }

    void setClimate(Climate c) {
        climate = c;
    }

    private void addDivider(Context c) {
        View v = rule(c, true);
        LayoutParams lp = new LayoutParams(Math.max(1, dp(c, 1)), LayoutParams.MATCH_PARENT);
        lp.bottomMargin = dp(c, 8);
        addView(v, lp);
    }

    private OnClickListener cmd(final int k) {
        return new OnClickListener() {
            @Override
            public void onClick(View v) {
                send(k);
            }
        };
    }

    private void send(int k) {
        if (climate == null || !climate.send(k, 0)) {
            Toast.makeText(getContext(), "Komut gitmedi: " + (climate == null ? "klima yok" : climate.lastError), Toast.LENGTH_LONG).show();
        }
    }

    private LedKey key(Context c, String s, int k) {
        LedKey t = new LedKey(c, s);
        t.setOnClickListener(cmd(k));
        return t;
    }

    private TextView bigNumber(Context c) {
        TextView t = label(c, "--", 80, TXT, condLight());
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return t;
    }

    private LinearLayout tempBlock(Context c, String title, Dial dial, int up, int down) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(HORIZONTAL);
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(VERTICAL);
        left.addView(label(c, title, 12, DIM, mono()));
        LayoutParams dl = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        dl.bottomMargin = dp(c, 8);
        left.addView(dial, dl);
        box.addView(left, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        LinearLayout btns = new LinearLayout(c);
        btns.setOrientation(VERTICAL);
        btns.setPadding(0, dp(c, 22), 0, dp(c, 14));
        btns.addView(stepKey(c, "+", cmd(up)), new LayoutParams(dp(c, 52), 0, 1f));
        LayoutParams mp = new LayoutParams(dp(c, 52), 0, 1f);
        mp.topMargin = dp(c, 8);
        btns.addView(stepKey(c, "−", cmd(down)), mp);
        LayoutParams bp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT);
        bp.rightMargin = dp(c, 18);
        box.addView(btns, bp);
        return box;
    }

    /** Düğme bırakılınca hedefe 0,5°'lik adımlarla gider. */
    private void stepTo(final boolean leftSide, final float target) {
        stepH.removeCallbacksAndMessages(leftSide ? "L" : "R");
        Runnable r = new Runnable() {
            int guard = 0;

            @Override
            public void run() {
                int raw = leftSide ? rawL : rawR;
                if (raw <= 0 || raw >= 0xFE || ++guard > 40) return;
                int want = Math.round(target * 2);
                if (raw == want) return;
                if (leftSide) send(raw < want ? Climate.L_UP : Climate.L_DOWN);
                else send(raw < want ? Climate.R_UP : Climate.R_DOWN);
                stepH.postAtTime(this, leftSide ? "L" : "R", android.os.SystemClock.uptimeMillis() + 320);
            }
        };
        stepH.postAtTime(r, leftSide ? "L" : "R", android.os.SystemClock.uptimeMillis());
    }

    private static boolean numeric(int raw) {
        return raw > 0 && raw < 0xFE;
    }

    private static String fmt(int raw) {
        if (raw == 0) return "LO";
        if (raw == 0xFF) return "HI";
        if (raw <= 0 || raw == 0xFE) return "--";
        return String.format(Locale.US, "%.1f", raw / 2f);
    }

    private int dp(float v) {
        return dp(getContext(), v);
    }

    void update(Climate.State s) {
        boolean valid = s != null && s.valid;
        boolean pw = valid && s.power;
        powerOn = pw;
        rawL = valid ? s.tempL : -1;
        rawR = valid ? s.tempR : -1;
        dialL.set(numeric(rawL) ? rawL / 2f : (rawL == 0 ? 16 : rawL == 0xFF ? 30 : -1), numeric(rawL) ? null : fmt(rawL), pw);
        dialR.set(numeric(rawR) ? rawR / 2f : (rawR == 0 ? 16 : rawR == 0xFF ? 30 : -1), numeric(rawR) ? null : fmt(rawR), pw);
        int f = pw ? Math.min(FAN_MAX, s.fan) : 0;
        fan.set(f);
        fanText.setText(pw ? f + "/" + FAN_MAX : "KAPALI");
        auto.set(pw && s.auto);
        ac.set(pw && s.ac);
        recirc.set(pw && s.recirc);
        front.set(valid && s.frontDefog);
        rear.set(valid && s.rearDefog);
        power.setText(pw ? "KAPAT" : "AÇ");
        power.set(false);
    }
}
