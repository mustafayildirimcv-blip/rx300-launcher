package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.Locale;

/**
 * Fabrika ekranı tarzı alt klima paneli.
 * Üst sıra: ÖN CAM · ARKA · BUĞU · BUZ · [YÜZ | YÜZ+AYAK | AYAK | AYAK+CAM] · DUAL
 * Alt sıra: (sıcaklık)  AUTO  fan  − ───●─── +  iç hava  A/C  ⏻  (sıcaklık)
 */
final class OemConsole extends LinearLayout {

    // ---- çizimde nesne üretmemek için önbellek (A133'te sürüklerken çöp toplayıcı takılmasın)
    private static final RectF TMP = new RectF();
    private static final java.util.HashMap<Integer, PorterDuffColorFilter> TINTS = new java.util.HashMap<>();
    private static final java.util.HashMap<String, Shader> SHADERS = new java.util.HashMap<>();

    /** Sadece doğrudan çizime verilecek geçici dikdörtgen (saklama!). */
    static RectF R(float l, float t, float r, float b) {
        TMP.set(l, t, r, b);
        return TMP;
    }

    static PorterDuffColorFilter tint(int col) {
        PorterDuffColorFilter f = TINTS.get(col);
        if (f == null) TINTS.put(col, f = new PorterDuffColorFilter(col, PorterDuff.Mode.SRC_IN));
        return f;
    }

    static Shader lin(float x0, float y0, float x1, float y1, int c0, int c1) {
        String k = "L" + x0 + "," + y0 + "," + x1 + "," + y1 + "," + c0 + "," + c1;
        Shader sh = SHADERS.get(k);
        if (sh == null) {
            if (SHADERS.size() > 64) SHADERS.clear();
            SHADERS.put(k, sh = new LinearGradient(x0, y0, x1, y1, c0, c1, Shader.TileMode.CLAMP));
        }
        return sh;
    }

    static Shader halo(float cx, float cy, float r, int col) {
        String k = "H" + cx + "," + cy + "," + r + "," + col;
        Shader sh = SHADERS.get(k);
        if (sh == null) {
            if (SHADERS.size() > 64) SHADERS.clear();
            SHADERS.put(k, sh = new android.graphics.RadialGradient(cx, cy, r, new int[]{col, 0x00000000}, new float[]{0.75f, 1f}, Shader.TileMode.CLAMP));
        }
        return sh;
    }


    static final int FAN_MAX = 5;

    static android.widget.TextView label(Context c, String s, float sp, int color, Typeface tf) {
        android.widget.TextView t = new android.widget.TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        return t;
    }

    /** Sıcaklığa göre renk: 16 °C mavi, 22 °C nötr, 30 °C kırmızı. */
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

    static final int BG = 0xFF0A0C10;
    static final int TXT = 0xFFE8ECF2;
    static final int DIM = 0xFF808896;
    static final int LINE = 0xFF2C323C;
    static final int ACC = 0xFF78AAFF;
    static final int ON = 0xFFEBF0F8;
    static final int SEL = 0xFF28344C;

    interface ModeView {
        void setLit(boolean on);

        void setStatus(String s);
    }

    interface ModeListener {
        void onMode(boolean defrost, ModeView v);
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static float sp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.getResources().getDisplayMetrics());
    }

    static Drawable icon(Context c, String name) {
        int id = c.getResources().getIdentifier(name, "drawable", c.getPackageName());
        return id == 0 ? null : c.getResources().getDrawable(id, null).mutate();
    }

    static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    // ------------------------------------------------------------ üst sıra tuşu

    /** Simgeli ya da yazılı küçük tuş; açıkken beyaz ve altında mavi çizgi. */
    static final class Toggle extends View implements ModeView {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Drawable icon;
        private final String label;
        private final boolean textOnly;
        private boolean on;
        private String status;

        Toggle(Context c, String iconName, String label) {
            super(c);
            this.icon = iconName == null ? null : OemConsole.icon(c, iconName);
            this.label = label;
            this.textOnly = icon == null;
            setClickable(true);
        }

        public void setLit(boolean v) {
            on = v;
            invalidate();
        }

        public void setStatus(String s) {
            status = s;
            invalidate();
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            Context x = getContext();
            float cx = getWidth() / 2f;
            if (isPressed()) {
                p.setColor(0x22FFFFFF);
                c.drawRoundRect(R(dp(x, 4), dp(x, 2), getWidth() - dp(x, 4), getHeight() - dp(x, 2)), dp(x, 10), dp(x, 10), p);
            }
            int col = on ? ON : DIM;
            if (textOnly) {
                p.setColor(col);
                p.setTypeface(medium());
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(sp(x, 17));
                c.drawText(label, cx, getHeight() / 2f - dp(x, 2), p);
            } else {
                int s = dp(x, 30);
                icon.setColorFilter(tint(col));
                icon.setBounds((int) cx - s / 2, dp(x, 4), (int) cx + s / 2, dp(x, 4) + s);
                icon.draw(c);
                p.setColor(DIM);
                p.setTypeface(medium());
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(sp(x, 11));
                c.drawText(label, cx, dp(x, 4) + s + dp(x, 12), p);
            }
            if (status != null) {
                p.setColor(ACC);
                p.setTextSize(sp(x, 10));
                p.setTypeface(Typeface.DEFAULT);
                c.drawText(status, cx, getHeight() - dp(x, 2), p);
            } else if (on) {
                p.setColor(ACC);
                float w = dp(x, 16);
                c.drawRoundRect(R(cx - w, getHeight() - dp(x, 5), cx + w, getHeight() - dp(x, 2)), dp(x, 2), dp(x, 2), p);
            }
        }
    }

    // ------------------------------------------------------------ kapat tuşu

    /** Kırmızı zeminli KAPAT tuşu; klima kapalıyken koyu zeminli AÇ olur. */
    static final class PowerButton extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Drawable icon;
        private boolean on;

        PowerButton(Context c) {
            super(c);
            icon = OemConsole.icon(c, "ic_power");
            setClickable(true);
        }

        void setOn(boolean v) {
            on = v;
            invalidate();
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            Context x = getContext();
            float w = getWidth(), h = getHeight(), r = dp(x, 14);
            int fill = on ? (isPressed() ? 0xFF8E1B1B : 0xFFC62828) : (isPressed() ? 0xFF2A3446 : 0xFF1C2433);
            p.setStyle(Paint.Style.FILL);
            p.setColor(fill);
            c.drawRoundRect(R(0, 0, w, h), r, r, p);
            if (on && !isPressed()) {
                // üstten hafif ışık
                p.setShader(lin(0, 0, 0, h, 0x33FFFFFF, 0x00FFFFFF));
                c.drawRoundRect(R(0, 0, w, h / 2f), r, r, p);
                p.setShader(null);
            }
            int col = on ? 0xFFFFFFFF : DIM;
            int s = dp(x, 26);
            if (icon != null) {
                icon.setColorFilter(tint(col));
                icon.setBounds((int) (w - s) / 2, dp(x, 9), (int) (w + s) / 2, dp(x, 9) + s);
                icon.draw(c);
            }
            p.setColor(col);
            p.setTypeface(medium());
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(sp(x, 13));
            c.drawText(on ? "KAPAT" : "AÇ", w / 2f, h - dp(x, 10), p);
        }
    }

    // ------------------------------------------------------------ hava yönü seçici

    /** Dört bölmeli hava yönü seçici; seçili bölme klimanın gerçek modunu gösterir. */
    final class ModeSelector extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String[] labels = {"YÜZ", "YÜZ+AYAK", "AYAK", "AYAK+CAM"};
        private int active = -1;
        private int pressed = -1;

        ModeSelector(Context c) {
            super(c);
        }

        void set(int a) {
            active = a;
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int i = Math.max(0, Math.min(3, (int) (e.getX() / (getWidth() / 4f))));
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressed = i;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    pressed = -1;
                    invalidate();
                    modeTo(i);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    pressed = -1;
                    invalidate();
                    return true;
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas c) {
            Context x = getContext();
            float w = getWidth(), h = getHeight(), r = dp(x, 12);
            RectF box = new RectF(1, 1, w - 1, h - 1);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF181C24);
            c.drawRoundRect(box, r, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, dp(x, 1)));
            p.setColor(LINE);
            c.drawRoundRect(box, r, r, p);
            float cw = w / 4f;
            for (int i = 0; i < 4; i++) {
                float x0 = i * cw;
                boolean sel = i == active;
                if (sel || i == pressed) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(sel ? SEL : 0x22FFFFFF);
                    c.drawRoundRect(R(x0 + dp(x, 3), dp(x, 3), x0 + cw - dp(x, 3), h - dp(x, 3)), dp(x, 10), dp(x, 10), p);
                }
                if (i > 0 && i != active && i - 1 != active) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(LINE);
                    c.drawLine(x0, dp(x, 10), x0, h - dp(x, 10), p);
                }
                int col = sel ? ON : DIM;
                person(c, x0 + cw / 2f + dp(x, 6), dp(x, 22), sel ? 0xFFFF4D45 : col, sel ? ACC : col, i == 0 || i == 1, i >= 1, i == 3);
                p.setStyle(Paint.Style.FILL);
                p.setColor(col);
                p.setTypeface(sel ? medium() : Typeface.DEFAULT);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(sp(x, 11));
                c.drawText(labels[i], x0 + cw / 2f, h - dp(x, 7), p);
            }
        }

        /** Koltukta oturan insan ve hava okları. */
        private void person(Canvas c, float cx, float cy, int col, int arrowCol, boolean face, boolean feet, boolean cam) {
            Context x = getContext();
            float k = dp(x, 1) * 1.15f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(x, 2));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(col);
            android.graphics.Path seat = new android.graphics.Path();
            seat.moveTo(cx + 8 * k, cy - 12 * k);
            seat.lineTo(cx + 4 * k, cy + 8 * k);
            seat.lineTo(cx - 8 * k, cy + 8 * k);
            c.drawPath(seat, p);
            c.drawCircle(cx + 2 * k, cy - 15 * k, 3 * k, p);
            android.graphics.Path body = new android.graphics.Path();
            body.moveTo(cx + 3 * k, cy - 10 * k);
            body.lineTo(cx + 1 * k, cy + 4 * k);
            body.lineTo(cx - 7 * k, cy + 5 * k);
            body.lineTo(cx - 8 * k, cy + 13 * k);
            c.drawPath(body, p);
            p.setColor(arrowCol);
            if (face) arrow(c, cx - 22 * k, cy - 13 * k, cx - 7 * k, cy - 13 * k, k);
            if (feet) arrow(c, cx - 22 * k, cy + 12 * k, cx - 13 * k, cy + 12 * k, k);
            if (cam) arrow(c, cx - 19 * k, cy - 3 * k, cx - 12 * k, cy - 21 * k, k);
        }

        private void arrow(Canvas c, float x0, float y0, float x1, float y1, float k) {
            c.drawLine(x0, y0, x1, y1, p);
            double a = Math.atan2(y1 - y0, x1 - x0);
            float L = 5 * k;
            for (int s = -1; s <= 1; s += 2) {
                c.drawLine(x1, y1, (float) (x1 - L * Math.cos(a + s * 0.6)), (float) (y1 - L * Math.sin(a + s * 0.6)), p);
            }
        }
    }

    // ------------------------------------------------------------ sıcaklık düğmesi

    /** Yuvarlak cam görünümlü sıcaklık düğmesi; parmakla döndürülür. */
    final class Knob extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final boolean left;
        private float value = -1, drag = -1;
        private String special;
        private boolean on;

        Knob(Context c, boolean left) {
            super(c);
            this.left = left;
        }

        void set(float v, String sp, boolean power) {
            value = v;
            special = sp;
            on = power;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            Context x = getContext();
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float rad = Math.min(getWidth(), getHeight()) / 2f - dp(x, 8);
            float v = drag >= 0 ? drag : value;
            int tc = on && v >= 16 ? tempColor(v) : 0xFF555B66;
            // dış hale
            p.setStyle(Paint.Style.FILL);
            p.setShader(halo(cx, cy, rad + dp(x, 8), (tc & 0x00FFFFFF) | 0x55000000));
            c.drawCircle(cx, cy, rad + dp(x, 8), p);
            p.setShader(null);
            // metal kenar
            p.setShader(lin(0, cy - rad, 0, cy + rad, 0xFF6A7280, 0xFF2A2F38));
            c.drawCircle(cx, cy, rad, p);
            p.setShader(null);
            p.setColor(0xFF16191F);
            c.drawCircle(cx, cy, rad - dp(x, 3), p);
            // renk halkası
            float rr = rad - dp(x, 9);
            r.set(cx - rr, cy - rr, cx + rr, cy + rr);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(x, 6));
            p.setColor(0xFF2A2F38);
            c.drawArc(r, 135, 270, false, p);
            if (v >= 16 && v <= 30) {
                float frac = (v - 16) / 14f;
                int n = Math.max(1, (int) (frac * 36));
                for (int i = 0; i < n; i++) {
                    p.setColor(on ? tempColor(16 + 14 * frac * (i + 1) / n) : 0xFF555B66);
                    c.drawArc(r, 135 + 270 * frac * i / n, 270 * frac / n + 0.6f, false, p);
                }
            }
            // cam iç yüz
            p.setStyle(Paint.Style.FILL);
            float ir = rad - dp(x, 17);
            p.setShader(lin(0, cy - ir, 0, cy + ir, 0xFF232833, 0xFF0E1015));
            c.drawCircle(cx, cy, ir, p);
            p.setShader(null);
            // değer
            p.setColor(on ? (drag >= 0 ? ACC : TXT) : DIM);
            p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(sp(x, 30));
            String txt = special != null && drag < 0 ? special
                    : (v < 0 ? "--" : (v % 1 == 0 ? String.valueOf((int) v) : String.format(Locale.US, "%.1f", v)));
            c.drawText(txt, cx, cy + sp(x, 10), p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (value < 16 && special == null) return false;
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            double ang = Math.toDegrees(Math.atan2(e.getY() - cy, e.getX() - cx));
            double rel = ang - 135;
            while (rel < 0) rel += 360;
            if (rel > 270) rel = rel > 315 ? 0 : 270;
            float t = Math.round((16 + 14 * (float) (rel / 270)) * 2) / 2f;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                case MotionEvent.ACTION_MOVE:
                    drag = t;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    float target = drag;
                    drag = -1;
                    invalidate();
                    if (target >= 16) tempTo(left, target);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    drag = -1;
                    invalidate();
                    return true;
            }
            return false;
        }
    }

    // ------------------------------------------------------------ fan kaydırıcı

    /** 5 kademeli fan kaydırıcısı. */
    final class FanSlider extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int level;
        private boolean on;
        private int drag = -1;

        FanSlider(Context c) {
            super(c);
        }

        void set(int l, boolean power) {
            level = l;
            on = power;
            invalidate();
        }

        private float xFor(int l) {
            float pad = dp(getContext(), 14);
            return pad + (getWidth() - 2 * pad) * (l - 1) / (float) (FAN_MAX - 1);
        }

        @Override
        protected void onDraw(Canvas c) {
            Context x = getContext();
            float cy = getHeight() / 2f;
            int shown = drag > 0 ? drag : level;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF323844);
            c.drawRoundRect(R(xFor(1), cy - dp(x, 2), xFor(FAN_MAX), cy + dp(x, 2)), dp(x, 2), dp(x, 2), p);
            for (int i = 1; i <= FAN_MAX; i++) {
                p.setColor(0xFF505866);
                c.drawCircle(xFor(i), cy, dp(x, 3), p);
            }
            if (on && shown > 0) {
                p.setColor(ACC);
                c.drawRoundRect(R(xFor(1), cy - dp(x, 2), xFor(shown), cy + dp(x, 2)), dp(x, 2), dp(x, 2), p);
                p.setColor(ON);
                c.drawCircle(xFor(shown), cy, dp(x, 12), p);
                p.setColor(ACC);
                c.drawCircle(xFor(shown), cy, dp(x, 5), p);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float pad = dp(getContext(), 14);
            float f = (e.getX() - pad) / (getWidth() - 2 * pad);
            int l = Math.max(1, Math.min(FAN_MAX, Math.round(1 + f * (FAN_MAX - 1))));
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                case MotionEvent.ACTION_MOVE:
                    drag = l;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    int t = drag;
                    drag = -1;
                    invalidate();
                    if (t > 0) fanTo(t);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    drag = -1;
                    invalidate();
                    return true;
            }
            return true;
        }
    }

    // ------------------------------------------------------------ panel

    private Climate climate;
    private final Handler h = new Handler();
    private final Toggle front, rear, defog, defrost, dual, auto, ac, recirc;
    private final PowerButton power;
    private final ModeSelector modes;
    RoadViews.LimitBadge badge;
    RoadViews.RoadInfo roadInfo;
    private final Knob knobL, knobR;
    private final FanSlider fan;
    private final android.widget.TextView fanLevel;
    private Climate.State st;
    private ModeListener modeListener;

    OemConsole(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));

        // üst sıra
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        front = new Toggle(c, "ic_defrost_f", "ÖN CAM");
        rear = new Toggle(c, "ic_defrost_r", "ARKA");
        defog = new Toggle(c, null, "BUĞU");
        defrost = new Toggle(c, null, "BUZ");
        modes = new ModeSelector(c);
        dual = new Toggle(c, null, "DUAL");
        front.setOnClickListener(cmd(Climate.FRONT_DEFOG));
        rear.setOnClickListener(cmd(Climate.REAR_DEFOG));
        dual.setOnClickListener(cmd(Climate.DUAL));
        defog.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (modeListener != null) modeListener.onMode(false, defog);
            }
        });
        defrost.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (modeListener != null) modeListener.onMode(true, defrost);
            }
        });
        badge = new RoadViews.LimitBadge(c);
        top.addView(badge, new LayoutParams(dp(c, 110), LayoutParams.MATCH_PARENT));
        for (View v : new View[]{front, rear, defog, defrost}) top.addView(v, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        LayoutParams mp = new LayoutParams(dp(c, 420), LayoutParams.MATCH_PARENT);
        mp.leftMargin = dp(c, 12);
        mp.rightMargin = dp(c, 12);
        top.addView(modes, mp);
        top.addView(dual, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        roadInfo = new RoadViews.RoadInfo(c);
        top.addView(roadInfo, new LayoutParams(dp(c, 110), LayoutParams.MATCH_PARENT));
        addView(top, new LayoutParams(LayoutParams.MATCH_PARENT, dp(c, 60)));

        // alt sıra
        LinearLayout bot = new LinearLayout(c);
        bot.setGravity(Gravity.CENTER_VERTICAL);
        knobL = new Knob(c, true);
        knobR = new Knob(c, false);
        auto = new Toggle(c, null, "AUTO");
        auto.setOnClickListener(cmd(Climate.AUTO));
        fanLevel = label(c, "OFF", 20, TXT, medium());
        fanLevel.setGravity(Gravity.CENTER_VERTICAL);
        Drawable fi = icon(c, "ic_fan");
        if (fi != null) {
            fi.setColorFilter(tint(DIM));
            fi.setBounds(0, 0, dp(c, 26), dp(c, 26));
            fanLevel.setCompoundDrawables(fi, null, null, null);
            fanLevel.setCompoundDrawablePadding(dp(c, 10));
        }
        fan = new FanSlider(c);
        android.widget.TextView minus = step(c, "−", Climate.FAN_DOWN);
        android.widget.TextView plus = step(c, "+", Climate.FAN_UP);
        recirc = new Toggle(c, "ic_recirc", "İÇ HAVA");
        recirc.setOnClickListener(cmd(Climate.RECIRC));
        ac = new Toggle(c, null, "A/C");
        ac.setOnClickListener(cmd(Climate.AC));
        power = new PowerButton(c);
        power.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                send(st != null && st.power ? Climate.POWER : Climate.AUTO);
            }
        });
        bot.addView(knobL, new LayoutParams(dp(c, 140), LayoutParams.MATCH_PARENT));
        LayoutParams pwp = new LayoutParams(dp(c, 92), dp(c, 76));
        pwp.leftMargin = dp(c, 6);
        pwp.rightMargin = dp(c, 14);
        bot.addView(power, pwp);
        bot.addView(auto, new LayoutParams(dp(c, 90), dp(c, 64)));
        LayoutParams fl = new LayoutParams(dp(c, 84), LayoutParams.MATCH_PARENT);
        fl.leftMargin = dp(c, 6);
        bot.addView(fanLevel, fl);
        bot.addView(minus, new LayoutParams(dp(c, 56), dp(c, 64)));
        bot.addView(fan, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        bot.addView(plus, new LayoutParams(dp(c, 56), dp(c, 64)));
        bot.addView(recirc, new LayoutParams(dp(c, 80), dp(c, 64)));
        bot.addView(ac, new LayoutParams(dp(c, 76), dp(c, 64)));
        bot.addView(knobR, new LayoutParams(dp(c, 140), LayoutParams.MATCH_PARENT));
        addView(bot, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        update(null);
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
    }

    @Override
    protected void onSizeChanged(int w, int hh, int ow, int oh) {
        super.onSizeChanged(w, hh, ow, oh);
        setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF12151B, 0xFF0B0D11}));
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
    }

    void setClimate(Climate c) {
        climate = c;
    }

    void setModeListener(ModeListener l) {
        modeListener = l;
    }

    ModeView defogView() {
        return defog;
    }

    ModeView defrostView() {
        return defrost;
    }

    private android.widget.TextView step(Context c, String s, int k) {
        android.widget.TextView t = label(c, s, 30, TXT, Typeface.create("sans-serif-light", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
        android.graphics.drawable.GradientDrawable dn = new android.graphics.drawable.GradientDrawable();
        dn.setColor(0x22FFFFFF);
        dn.setCornerRadius(dp(c, 12));
        sl.addState(new int[]{android.R.attr.state_pressed}, dn);
        sl.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        t.setBackground(sl);
        t.setOnClickListener(cmd(k));
        return t;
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

    // --- hedefe adım adım gitme

    void tempTo(final boolean left, final float target) {
        final Object tok = left ? "L" : "R";
        h.removeCallbacksAndMessages(tok);
        h.postAtTime(new Runnable() {
            int guard;

            @Override
            public void run() {
                if (st == null || ++guard > 40) return;
                int raw = left ? st.tempL : st.tempR;
                if (raw <= 0 || raw >= 0xFE) return;
                int want = Math.round(target * 2);
                if (raw == want) return;
                send(left ? (raw < want ? Climate.L_UP : Climate.L_DOWN) : (raw < want ? Climate.R_UP : Climate.R_DOWN));
                h.postAtTime(this, tok, SystemClock.uptimeMillis() + 320);
            }
        }, tok, SystemClock.uptimeMillis());
    }

    void fanTo(final int target) {
        final Object tok = "F";
        h.removeCallbacksAndMessages(tok);
        h.postAtTime(new Runnable() {
            int guard;

            @Override
            public void run() {
                if (st == null || ++guard > 12) return;
                int cur = st.power ? st.fan : 0;
                if (cur == target) return;
                send(cur < target ? Climate.FAN_UP : Climate.FAN_DOWN);
                h.postAtTime(this, tok, SystemClock.uptimeMillis() + 400);
            }
        }, tok, SystemClock.uptimeMillis());
    }

    private static int modeIndex(Climate.State s) {
        if (s == null || !s.valid) return -1;
        if (s.modeFace && s.modeFeet) return 1;
        if (s.modeFace) return 0;
        if (s.modeFeet && s.modeUp) return 3;
        if (s.modeFeet) return 2;
        return -1;
    }

    /**
     * Hava yönünü seç: 0 YÜZ, 1 YÜZ+AYAK, 2 AYAK, 3 AYAK+CAM.
     * Doğrudan yön komutu gönderilir (MODE tuşunu art arda basmak bu araçta klimayı kapatıyordu).
     * 1,5 sn sonra yön tutmadıysa bir kez daha denenir.
     */
    void modeTo(final int target) {
        final int[] cmd = {Climate.M_FACE, Climate.M_FACE_FEET, Climate.M_FEET, Climate.M_FEET_DEF};
        if (target < 0 || target > 3) return;
        final Object tok = "M";
        h.removeCallbacksAndMessages(tok);
        send(cmd[target]);
        h.postAtTime(new Runnable() {
            @Override
            public void run() {
                if (st != null && st.power && modeIndex(st) != target) send(cmd[target]);
            }
        }, tok, SystemClock.uptimeMillis() + 1500);
    }

    /** Klimayı aç: AUTO, ardından fan 2. */
    void powerOnFan2() {
        send(Climate.AUTO);
        final Object tok = "P";
        h.removeCallbacksAndMessages(tok);
        h.postAtTime(new Runnable() {
            @Override
            public void run() {
                fanTo(2);
            }
        }, tok, SystemClock.uptimeMillis() + 2500);
    }

    private static boolean numeric(int raw) {
        return raw > 0 && raw < 0xFE;
    }

    private static String special(int raw) {
        if (raw == 0) return "LO";
        if (raw == 0xFF) return "HI";
        return numeric(raw) ? null : "--";
    }

    void update(Climate.State s) {
        st = s;
        boolean valid = s != null && s.valid;
        boolean pw = valid && s.power;
        int l = valid ? s.tempL : -1, r = valid ? s.tempR : -1;
        knobL.set(numeric(l) ? l / 2f : -1, special(l), pw);
        knobR.set(numeric(r) ? r / 2f : -1, special(r), pw);
        int f = pw ? Math.min(FAN_MAX, s.fan) : 0;
        fan.set(f, pw);
        fanLevel.setText(pw && f > 0 ? String.valueOf(f) : "OFF");
        auto.setLit(pw && s.auto);
        ac.setLit(pw && s.ac);
        recirc.setLit(pw && s.recirc);
        front.setLit(valid && s.frontDefog);
        rear.setLit(valid && s.rearDefog);
        dual.setLit(valid && s.dual);
        power.setOn(pw);
        modes.set(pw ? modeIndex(s) : -1);
    }
}
