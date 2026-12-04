package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** Klima panelinin üst sırasındaki iki küçük gösterge: hız sınırı + hız, yol adı + ileri bilgi. */
final class RoadViews {

    static final int RED = 0xFFE53935;
    static final int AMBER = 0xFFFFB020;

    /** Sol: hız sınırı levhası ve anlık hız. */
    static final class LimitBadge extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int limit = -1;          // -1 gizli, 0 bilinmiyor, 255 sınırsız
        boolean estimated, conditional;
        int speed = -1;
        boolean blink;

        LimitBadge(Context c) {
            super(c);
        }

        void set(int limit, boolean est, boolean cond, int speed) {
            this.limit = limit;
            this.estimated = est;
            this.conditional = cond;
            this.speed = speed;
            invalidate();
        }

        boolean over() {
            return limit > 0 && limit < 255 && speed > limit + 5;
        }

        void tick() {
            if (over()) {
                blink = !blink;
                invalidate();
            } else if (blink) {
                blink = false;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            Context x = getContext();
            float h = getHeight();
            float r = Math.min(h / 2f - OemConsole.dp(x, 5), OemConsole.dp(x, 24));
            float cx = OemConsole.dp(x, 6) + r, cy = h / 2f;
            if (limit >= 0) {
                p.setStyle(Paint.Style.FILL);
                boolean flash = over() && blink;
                if (limit == 255) {
                    p.setColor(0xFFF2F2F2);
                    c.drawCircle(cx, cy, r, p);
                    p.setColor(0xFF555555);
                    p.setStrokeWidth(OemConsole.dp(x, 1.5f));
                    for (int i = -2; i <= 2; i++) {
                        float o = i * r * 0.22f;
                        c.drawLine(cx - r * 0.6f + o, cy + r * 0.6f + o, cx + r * 0.6f + o, cy - r * 0.6f + o, p);
                    }
                } else if (limit == 0) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(OemConsole.dp(x, 2));
                    p.setColor(0xFF3A404C);
                    c.drawCircle(cx, cy, r - OemConsole.dp(x, 1), p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(OemConsole.DIM);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(OemConsole.sp(x, 14));
                    c.drawText("?", cx, cy + OemConsole.sp(x, 5), p);
                } else {
                    p.setColor(flash ? RED : 0xFFF5F5F5);
                    c.drawCircle(cx, cy, r, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(r * 0.2f);
                    p.setColor(RED);
                    c.drawCircle(cx, cy, r - r * 0.1f, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(flash ? 0xFFFFFFFF : 0xFF111111);
                    p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(limit >= 100 ? r * 0.72f : r * 0.9f);
                    c.drawText(String.valueOf(limit), cx, cy + p.getTextSize() * 0.36f, p);
                    if (estimated || conditional) {
                        p.setColor(conditional ? AMBER : OemConsole.DIM);
                        p.setTextSize(OemConsole.sp(x, 11));
                        p.setTypeface(Typeface.DEFAULT_BOLD);
                        c.drawText(conditional ? "⏱" : "~", cx + r * 0.95f, cy - r * 0.7f, p);
                    }
                }
            }
            if (speed >= 0) {
                float tx = cx + r + OemConsole.dp(x, 8);
                p.setStyle(Paint.Style.FILL);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                p.setColor(over() ? RED : OemConsole.TXT);
                p.setTextSize(OemConsole.sp(x, 24));
                c.drawText(String.valueOf(speed), tx, cy + OemConsole.sp(x, 4), p);
                p.setColor(OemConsole.DIM);
                p.setTextSize(OemConsole.sp(x, 9));
                c.drawText("km/sa", tx, cy + OemConsole.sp(x, 16), p);
            }
        }
    }

    /** Sağ: yol adı ve altında radar / ileri sınır / tünel bilgisi. */
    static final class RoadInfo extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        String road = "", info = "";
        int infoColor = OemConsole.DIM;

        RoadInfo(Context c) {
            super(c);
            setClickable(true);
        }

        void set(String road, String info, int infoColor) {
            this.road = road == null ? "" : road;
            this.info = info == null ? "" : info;
            this.infoColor = infoColor;
            invalidate();
        }

        private String fit(String s, float w) {
            if (p.measureText(s) <= w) return s;
            while (s.length() > 1 && p.measureText(s + "…") > w) s = s.substring(0, s.length() - 1);
            return s + "…";
        }

        @Override
        protected void onDraw(Canvas c) {
            Context x = getContext();
            float w = getWidth() - OemConsole.dp(x, 6), cy = getHeight() / 2f;
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(OemConsole.medium());
            p.setColor(OemConsole.TXT);
            p.setTextSize(OemConsole.sp(x, 15));
            c.drawText(fit(road, w), OemConsole.dp(x, 4), cy - OemConsole.dp(x, 3), p);
            if (!info.isEmpty()) {
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setColor(infoColor);
                p.setTextSize(OemConsole.sp(x, 11));
                c.drawText(fit(info, w), OemConsole.dp(x, 4), cy + OemConsole.dp(x, 14), p);
            }
        }
    }
}
