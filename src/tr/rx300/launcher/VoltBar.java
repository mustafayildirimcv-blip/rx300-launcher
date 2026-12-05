package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** 11-15 V aralığını gösteren ince bar. 12.4 V altı ve 15 V üstü kırmızı. */
final class VoltBar extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float v = 12.6f;

    VoltBar(Context c) {
        super(c);
        track.setColor(0xFF2A261C);
    }

    void set(float volts) {
        v = volts;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight(), rad = h / 2f;
        r.set(0, 0, w, h);
        canvas.drawRoundRect(r, rad, rad, track);
        float f = Math.max(0f, Math.min(1f, (v - 11f) / 4f));
        fill.setColor((v < 12.4f || v > 15f) ? 0xFFD0664E : MainActivity.GOLD);
        r.set(0, 0, Math.max(h, w * f), h);
        canvas.drawRoundRect(r, rad, rad, fill);
    }
}
