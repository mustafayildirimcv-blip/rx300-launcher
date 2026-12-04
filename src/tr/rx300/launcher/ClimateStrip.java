package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Alt klima çubuğu:
 * [− 22° +]   ⏻  AUTO  [− ▮▮▮▯▯▯▯ +]  İÇ HAVA  A/C  ÖN  ARKA   [− 22° +]
 */
final class ClimateStrip extends LinearLayout {

    static final int ON = 0xFF4DA3FF;
    static final int ON_BG = 0xFF13263B;
    static final int OFF = 0xFF8B939E;
    static final int BTN = 0xFF161A1F;
    static final int BTN_DOWN = 0xFF262C34;

    private Climate climate;
    private final TextView tempL, tempR, auto, ac;
    private final IconButton power, recirc, front, rear;
    private final FanBar fanBar;

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    ClimateStrip(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(16), dp(10), dp(16), dp(14));
        setBackgroundColor(MainActivity.BG);

        tempL = tempText(c);
        tempR = tempText(c);
        addView(tempPill(c, tempL, Climate.L_DOWN, Climate.L_UP), new LayoutParams(dp(210), LayoutParams.MATCH_PARENT));

        LinearLayout mid = new LinearLayout(c);
        mid.setOrientation(HORIZONTAL);
        mid.setGravity(Gravity.CENTER);

        power = new IconButton(c, "ic_power", null, Climate.POWER);
        auto = textButton(c, "AUTO", Climate.AUTO);
        ac = textButton(c, "A/C", Climate.AC);
        recirc = new IconButton(c, "ic_recirc", null, Climate.RECIRC);
        front = new IconButton(c, "ic_defrost_f", null, Climate.FRONT_DEFOG);
        rear = new IconButton(c, "ic_defrost_r", null, Climate.REAR_DEFOG);
        fanBar = new FanBar(c);

        addMid(mid, power, dp(72));
        addMid(mid, auto, dp(96));
        addMid(mid, fanPill(c), dp(260));
        addMid(mid, recirc, dp(72));
        addMid(mid, ac, dp(80));
        addMid(mid, front, dp(72));
        addMid(mid, rear, dp(72));
        addView(mid, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));

        addView(tempPill(c, tempR, Climate.R_DOWN, Climate.R_UP), new LayoutParams(dp(210), LayoutParams.MATCH_PARENT));
        update(null);
    }

    void setClimate(Climate c) {
        climate = c;
    }

    private void addMid(LinearLayout mid, View v, int w) {
        LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, w);
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        mid.addView(v, lp);
    }

    private void send(int cmd) {
        if (climate == null || !climate.send(cmd, 0)) {
            Toast.makeText(getContext(), "Komut gitmedi: " + (climate == null ? "klima yok" : climate.lastError), Toast.LENGTH_LONG).show();
        }
    }

    private OnClickListener click(final int cmd) {
        return new OnClickListener() {
            @Override
            public void onClick(View v) {
                send(cmd);
            }
        };
    }

    private GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r);
        return g;
    }

    private Drawable pressable(int normal, float r) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, round(BTN_DOWN, r));
        s.addState(new int[]{}, round(normal, r));
        return s;
    }

    /** Kalın "−" ve "+" yazıları için küçük kare düğme. */
    private TextView stepButton(Context c, String s, int cmd) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        t.setBackground(pressable(0x00000000, dp(16)));
        t.setOnClickListener(click(cmd));
        return t;
    }

    private TextView tempText(Context c) {
        TextView t = new TextView(c);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        return t;
    }

    private LinearLayout tempPill(Context c, TextView value, int down, int up) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(round(BTN, dp(20)));
        box.addView(stepButton(c, "−", down), new LayoutParams(dp(64), LayoutParams.MATCH_PARENT));
        box.addView(value, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        box.addView(stepButton(c, "+", up), new LayoutParams(dp(64), LayoutParams.MATCH_PARENT));
        return box;
    }

    private LinearLayout fanPill(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(round(BTN, dp(20)));
        box.addView(stepButton(c, "−", Climate.FAN_DOWN), new LayoutParams(dp(56), LayoutParams.MATCH_PARENT));
        LayoutParams fp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        fp.topMargin = dp(16);
        fp.bottomMargin = dp(16);
        box.addView(fanBar, fp);
        box.addView(stepButton(c, "+", Climate.FAN_UP), new LayoutParams(dp(56), LayoutParams.MATCH_PARENT));
        return box;
    }

    private TextView textButton(Context c, String s, int cmd) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setOnClickListener(click(cmd));
        setOn(t, false);
        return t;
    }

    private void setOn(TextView t, boolean on) {
        t.setTextColor(on ? ON : OFF);
        t.setBackground(pressable(on ? ON_BG : BTN, dp(20)));
    }

    /** Ortasında simge olan düğme; açıkken simge mavi. */
    final class IconButton extends View {
        private final Drawable icon;
        private boolean on;

        IconButton(Context c, String name, String unused, int cmd) {
            super(c);
            icon = getResources().getDrawable(getResources().getIdentifier(name, "drawable", c.getPackageName()), null).mutate();
            setClickable(true);
            setOnClickListener(click(cmd));
            set(false);
        }

        void set(boolean v) {
            on = v;
            icon.setColorFilter(new PorterDuffColorFilter(on ? ON : OFF, PorterDuff.Mode.SRC_IN));
            setBackground(pressable(on ? ON_BG : BTN, dp(20)));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int s = dp(34);
            int x = (getWidth() - s) / 2, y = (getHeight() - s) / 2;
            icon.setBounds(x, y, x + s, y + s);
            icon.draw(c);
        }
    }

    /** Fan seviyesi: soldan sağa büyüyen çubuklar ve ortada fan simgesi. */
    final class FanBar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Drawable icon;
        private int level, max = 7;
        private boolean power;

        FanBar(Context c) {
            super(c);
            icon = getResources().getDrawable(getResources().getIdentifier("ic_fan", "drawable", c.getPackageName()), null).mutate();
        }

        void set(int lvl, int mx, boolean pw) {
            level = lvl;
            max = mx > 0 ? mx : 7;
            power = pw;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth();
            int is = dp(26);
            icon.setColorFilter(new PorterDuffColorFilter(power && level > 0 ? ON : OFF, PorterDuff.Mode.SRC_IN));
            icon.setBounds(0, (int) (h - is) / 2, is, (int) (h + is) / 2);
            icon.draw(c);
            float x0 = is + dp(10), gap = dp(4);
            float bw = (w - x0 - gap * (max - 1)) / max;
            for (int i = 0; i < max; i++) {
                float bh = h * (0.35f + 0.65f * (i + 1) / max);
                float x = x0 + i * (bw + gap);
                r.set(x, h - bh, x + bw, h);
                p.setColor(power && i < level ? ON : 0xFF2A3038);
                c.drawRoundRect(r, dp(3), dp(3), p);
            }
        }
    }

    void update(Climate.State s) {
        boolean valid = s != null && s.valid;
        boolean pw = valid && s.power;
        tempL.setText(valid ? Climate.temp(s.tempL) : "--");
        tempR.setText(valid ? Climate.temp(s.tempR) : "--");
        tempL.setTextColor(pw ? 0xFFFFFFFF : OFF);
        tempR.setTextColor(pw ? 0xFFFFFFFF : OFF);
        power.set(pw);
        setOn(auto, pw && s.auto);
        setOn(ac, pw && s.ac);
        recirc.set(pw && s.recirc);
        front.set(valid && s.frontDefog);
        rear.set(valid && s.rearDefog);
        fanBar.set(pw ? s.fan : 0, valid ? s.fanMax : 7, pw);
    }
}
