package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

/**
 * 3.5 saniyelik RX300 acilis animasyonu.
 * Arka planda veri/ses on-yuklemesi surerken tam ekran gosterilir;
 * dokunulursa aninda kapanir ve bitince bitmap belleğini serbest birakir.
 */
public final class BootIntroView extends View {

    private static final long TOTAL_MS = 3500L;
    private static final long FADE_IN_MS = 450L;
    private static final long FADE_OUT_MS = 400L;

    private Bitmap bmp;
    private long startMs;
    private boolean finished;

    private final Paint imgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint bgPaint = new Paint();
    private final Paint sweepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dstRect = new RectF();
    private final RectF barRect = new RectF();
    private int lastSweepW = -1;

    public BootIntroView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
        bmp = BitmapFactory.decodeResource(context.getResources(), R.drawable.rx300_intro, opts);

        bgPaint.setColor(0xFF05070B);

        float d = context.getResources().getDisplayMetrics().density;
        titlePaint.setColor(0xFFF3F6FA);
        titlePaint.setTextAlign(Paint.Align.CENTER);
        titlePaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        titlePaint.setTextSize(26f * d);
        titlePaint.setLetterSpacing(0.18f);

        subPaint.setColor(0xFF8FA3B8);
        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        subPaint.setTextSize(13f * d);

        trackPaint.setColor(0x33FFFFFF);
        barPaint.setColor(0xFF00E5FF);

        startMs = SystemClock.uptimeMillis();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            finishIntro();
            return true;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (finished) return;

        long elapsed = SystemClock.uptimeMillis() - startMs;
        if (elapsed >= TOTAL_MS) {
            finishIntro();
            return;
        }

        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            postInvalidateOnAnimation();
            return;
        }

        float viewAlpha = 1f;
        if (elapsed < FADE_IN_MS) {
            viewAlpha = elapsed / (float) FADE_IN_MS;
        } else if (elapsed > TOTAL_MS - FADE_OUT_MS) {
            viewAlpha = (TOTAL_MS - elapsed) / (float) FADE_OUT_MS;
        }
        if (viewAlpha < 0f) viewAlpha = 0f;
        if (viewAlpha > 1f) viewAlpha = 1f;

        bgPaint.setAlpha((int) (255 * viewAlpha));
        canvas.drawRect(0f, 0f, w, h, bgPaint);

        float progress = elapsed / (float) TOTAL_MS;
        float scale = 0.94f + 0.08f * progress;

        if (bmp != null && !bmp.isRecycled()) {
            float bw = bmp.getWidth();
            float bh = bmp.getHeight();
            float fitScale = Math.max(w / bw, h / bh) * scale;
            float dw = bw * fitScale;
            float dh = bh * fitScale;
            float left = (w - dw) * 0.5f;
            float top = (h - dh) * 0.44f;
            dstRect.set(left, top, left + dw, top + dh);
            imgPaint.setAlpha((int) (255 * viewAlpha));
            canvas.drawBitmap(bmp, null, dstRect, imgPaint);
        }

        // Cyan / altin ufuk isik taramasi
        float sweepNorm = Math.min(1f, Math.max(0f, (elapsed - 300L) / 2200f));
        if (sweepNorm > 0f && sweepNorm < 1f) {
            float sweepW = w * 0.28f;
            if (lastSweepW != w) {
                lastSweepW = w;
                sweepPaint.setShader(new LinearGradient(
                        0f, 0f, sweepW, 0f,
                        new int[]{0x0000E5FF, 0x3800E5FF, 0x22FFD166, 0x00FFD166},
                        new float[]{0f, 0.45f, 0.72f, 1f},
                        Shader.TileMode.CLAMP));
            }
            float sx = -sweepW + (w + sweepW * 2f) * sweepNorm;
            sweepPaint.setAlpha((int) (255 * viewAlpha));
            canvas.save();
            canvas.translate(sx, 0f);
            canvas.drawRect(0f, 0f, sweepW, h, sweepPaint);
            canvas.restore();
        }

        float d = getResources().getDisplayMetrics().density;
        float barW = Math.min(w * 0.42f, 320f * d);
        float barH = 3.5f * d;
        float barX = (w - barW) * 0.5f;
        float barY = h - 46f * d;

        titlePaint.setAlpha((int) (255 * viewAlpha));
        subPaint.setAlpha((int) (220 * viewAlpha));
        trackPaint.setAlpha((int) (60 * viewAlpha));
        barPaint.setAlpha((int) (255 * viewAlpha));

        canvas.drawText("LEXUS RX300", w * 0.5f, barY - 30f * d, titlePaint);
        canvas.drawText("Sistem hazırlanıyor…", w * 0.5f, barY - 12f * d, subPaint);

        barRect.set(barX, barY, barX + barW, barY + barH);
        canvas.drawRoundRect(barRect, barH * 0.5f, barH * 0.5f, trackPaint);

        float fillW = barW * Math.min(1f, progress / 0.90f);
        barRect.set(barX, barY, barX + fillW, barY + barH);
        canvas.drawRoundRect(barRect, barH * 0.5f, barH * 0.5f, barPaint);

        postInvalidateOnAnimation();
    }

    public void finishIntro() {
        if (finished) return;
        finished = true;
        setVisibility(View.GONE);
        releaseBitmap();
        ViewParent p = getParent();
        if (p instanceof ViewGroup) {
            ((ViewGroup) p).removeView(this);
        }
    }

    private void releaseBitmap() {
        if (bmp != null && !bmp.isRecycled()) {
            bmp.recycle();
        }
        bmp = null;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        finished = true;
        releaseBitmap();
    }
}
