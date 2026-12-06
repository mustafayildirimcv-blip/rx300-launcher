package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Ana ekranda gerçek GPS konumu alınıp alınmadığını gösterir. */
final class GpsBadge extends View {
    private final Drive drive;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF background = new RectF(0, 0, 96, 56);
    private final Path pin = new Path();
    private boolean connected;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            update();
            postDelayed(this, 1000);
        }
    };

    GpsBadge(Context context) {
        super(context);
        drive = Drive.get(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription("GPS bağlantısı yok");
        pin.moveTo(27, 40);
        pin.cubicTo(25, 36, 18, 30, 18, 25);
        pin.cubicTo(18, 13, 36, 13, 36, 25);
        pin.cubicTo(36, 30, 29, 36, 27, 40);
        pin.close();
    }

    void start() {
        stop();
        tick.run();
    }

    void stop() {
        removeCallbacks(tick);
    }

    private void update() {
        boolean live = drive.hasLiveGps();
        if (connected == live) return;
        connected = live;
        setContentDescription(live ? "GPS bağlı" : "GPS bağlantısı yok");
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.scale(getWidth() / 96f, getHeight() / 56f);
        Theme.glass(canvas, paint, background, Theme.R_BTN, 1, false);
        paint.setColor(connected ? 0xFF4ADE80 : 0xFFF87171);
        paint.setStrokeWidth(2);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(pin, paint);
        canvas.drawCircle(27, 25, 3, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Theme.medium());
        paint.setTextSize(17);
        canvas.drawText("GPS", 44, 34, paint);
        canvas.restore();
    }
}
