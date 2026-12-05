package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** Ana ekranda büyük kısayol düğmesi: renkli simge, ad, alt bilgi (ör. "25 dk"). Sürerken rahat dokunulsun diye büyük. */
final class BigTile extends View {
    static final int HOME = 0, WORK = 1, PARK = 2, FUEL = 3, PHONE = 4, APPS = 5;
    private final int kind, color;
    private final String name;
    private String sub = "";
    private boolean pressed;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    BigTile(Context c, int kind, String name, int color) {
        super(c);
        this.kind = kind;
        this.name = name;
        this.color = color;
        setClickable(true);
        setLongClickable(true);
    }

    void setSub(String s) {
        if (s == null) s = "";
        if (!s.equals(sub)) {
            sub = s;
            invalidate();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) { pressed = true; invalidate(); }
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { pressed = false; invalidate(); }
        return super.onTouchEvent(e);
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        int w = getWidth(), h = getHeight();
        RectF r = new RectF(0, 0, w, h);
        p.setStyle(Paint.Style.FILL);
        p.setColor(pressed ? 0xFF243042 : 0xFF161B24);
        c.drawRoundRect(r, 20 * d, 20 * d, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d);
        p.setColor(0xFF2A313D);
        c.drawRoundRect(new RectF(0.5f, 0.5f, w - 0.5f, h - 0.5f), 20 * d, 20 * d, p);
        p.setStyle(Paint.Style.FILL);
        float ir = Math.min(22 * d, h * 0.18f), ix = 18 * d + ir, iy = 18 * d + ir;
        p.setColor(color);
        c.drawCircle(ix, iy, ir, p);
        icon(c, ix, iy, ir, d);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextAlign(Paint.Align.LEFT);
        float ts = Math.min(22 * d, h * 0.17f);
        p.setTextSize(ts);
        p.setColor(0xFFF0F3F8);
        float ny = sub.isEmpty() ? h - 22 * d : h - 22 * d - ts * 0.8f;
        c.drawText(name, 18 * d, ny, p);
        if (!sub.isEmpty()) {
            p.setTypeface(Typeface.DEFAULT);
            p.setTextSize(ts * 0.66f);
            p.setColor(0xFF8C96A5);
            c.drawText(sub, 18 * d, h - 18 * d, p);
        }
    }

    private void icon(Canvas c, float x, float y, float r, float d) {
        p.setColor(0xFFFFFFFF);
        float u = r / 21f;
        Path t = new Path();
        switch (kind) {
            case HOME:
                t.moveTo(x, y - 11 * u);
                t.lineTo(x + 12 * u, y + 1 * u);
                t.lineTo(x - 12 * u, y + 1 * u);
                t.close();
                c.drawPath(t, p);
                c.drawRect(x - 8 * u, y + 1 * u, x + 8 * u, y + 12 * u, p);
                p.setColor(color);
                c.drawRect(x - 2.5f * u, y + 5 * u, x + 2.5f * u, y + 12 * u, p);
                break;
            case WORK:
                c.drawRoundRect(new RectF(x - 11 * u, y - 5 * u, x + 11 * u, y + 11 * u), 3 * u, 3 * u, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.4f * u);
                c.drawRoundRect(new RectF(x - 5 * u, y - 10 * u, x + 5 * u, y - 4 * u), 2 * u, 2 * u, p);
                p.setStyle(Paint.Style.FILL);
                break;
            case PARK:
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(24 * u);
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText("P", x, y + 8.5f * u, p);
                break;
            case FUEL:
                c.drawRect(x - 9 * u, y - 11 * u, x + 4 * u, y + 12 * u, p);
                p.setColor(color);
                c.drawRect(x - 6 * u, y - 8 * u, x + 1 * u, y - 2 * u, p);
                p.setColor(0xFFFFFFFF);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.4f * u);
                p.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(x + 4 * u, y - 6 * u, x + 9 * u, y - 1 * u, p);
                c.drawLine(x + 9 * u, y - 1 * u, x + 9 * u, y + 8 * u, p);
                p.setStyle(Paint.Style.FILL);
                break;
            case PHONE:
                c.drawRoundRect(new RectF(x - 7 * u, y - 12 * u, x + 7 * u, y + 12 * u), 3 * u, 3 * u, p);
                p.setColor(color);
                c.drawRect(x - 4.5f * u, y - 8 * u, x + 4.5f * u, y + 6 * u, p);
                break;
            default:
                for (int i = 0; i < 2; i++)
                    for (int j = 0; j < 2; j++)
                        c.drawRoundRect(new RectF(x - 10 * u + i * 11 * u, y - 10 * u + j * 11 * u, x - 1 * u + i * 11 * u, y - 1 * u + j * 11 * u), 2 * u, 2 * u, p);
        }
    }
}
