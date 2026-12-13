package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

/**
 * 3.8 saniyelik modern RX300 acilis animasyonu:
 * - Araba 3D perspektifle yavasca saga-sola doner
 * - Xenon/LED farlar cift karsilama parlama (welcome flash) ile yanip soner
 * - Dokunulursa aninda kapanir, bitince bitmap bellegi serbest birakilir
 */
public final class BootIntroView extends View {

    private static final long TOTAL_MS = 3800L;
    private static final long FADE_IN_MS = 400L;
    private static final long FADE_OUT_MS = 450L;

    // rx300_intro.jpg uzerindeki far koordinatlari (0..1 normalize)
    private static final float HL_LEFT_X = 0.580f;
    private static final float HL_LEFT_Y = 0.485f;
    private static final float HL_RIGHT_X = 0.818f;
    private static final float HL_RIGHT_Y = 0.482f;
    private static final float FOG_LEFT_X = 0.562f;
    private static final float FOG_LEFT_Y = 0.625f;

    private Bitmap bmp;
    private final long startMs;
    private boolean finished;

    private final Camera camera = new Camera();
    private final Matrix camMatrix = new Matrix();

    private final Paint bgPaint = new Paint();
    private final Paint imgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flarePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF dstRect = new RectF();
    private final RectF barRect = new RectF();

    private float cachedGlowR = -1f;
    private RadialGradient mainGlowShader;
    private RadialGradient smallGlowShader;

    public BootIntroView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
        bmp = BitmapFactory.decodeResource(context.getResources(), R.drawable.rx300_intro, opts);

        bgPaint.setColor(0xFF04060A);

        PorterDuffXfermode screenMode = new PorterDuffXfermode(PorterDuff.Mode.SCREEN);
        glowPaint.setXfermode(screenMode);
        flarePaint.setXfermode(screenMode);

        float d = context.getResources().getDisplayMetrics().density;
        titlePaint.setColor(0xFFF3F6FA);
        titlePaint.setTextAlign(Paint.Align.CENTER);
        titlePaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        titlePaint.setTextSize(25f * d);
        titlePaint.setLetterSpacing(0.22f);

        subPaint.setColor(0xFF8CA2BA);
        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        subPaint.setTextSize(12.5f * d);

        trackPaint.setColor(0x33FFFFFF);
        barPaint.setColor(0xFF38BDF8);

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

    /** Cift karsilama parlama egrisi (0..1): 2 kez yanip soner, ortada nefes alir. */
    private static float headlightPulse(long ms) {
        if (ms < 320L) return 0f;
        if (ms < 680L) {
            float p = (ms - 320L) / 360f;
            return (float) Math.sin(p * Math.PI) * 0.92f;
        }
        if (ms < 820L) return 0.08f;
        if (ms < 1450L) {
            float p = (ms - 820L) / 630f;
            return 0.08f + 0.92f * (float) Math.sin(Math.min(1f, p) * Math.PI * 0.5f);
        }
        if (ms < 2600L) {
            float p = (ms - 1450L) / 1150f;
            return 0.85f + 0.15f * (float) Math.sin(p * Math.PI * 2f);
        }
        if (ms < 3300L) {
            float p = (ms - 2600L) / 700f;
            return Math.max(0f, 1f - p);
        }
        return 0f;
    }

    private void ensureGlowShaders(float r) {
        if (Math.abs(r - cachedGlowR) < 1f && mainGlowShader != null) return;
        cachedGlowR = r;
        mainGlowShader = new RadialGradient(
                0f, 0f, r,
                new int[]{0xFFFFFFFF, 0xFFE6F4FF, 0x887DD3FC, 0x0038BDF8},
                new float[]{0f, 0.20f, 0.52f, 1f},
                Shader.TileMode.CLAMP);
        smallGlowShader = new RadialGradient(
                0f, 0f, r * 0.65f,
                new int[]{0xEEFFFFFF, 0xAADBEAFE, 0x4438BDF8, 0x0038BDF8},
                new float[]{0f, 0.25f, 0.60f, 1f},
                Shader.TileMode.CLAMP);
    }

    private void drawLight(Canvas canvas, float x, float y, float radius, float intensity, boolean main) {
        if (intensity <= 0.01f) return;
        int alpha = (int) (255 * Math.min(1f, intensity));

        glowPaint.setShader(main ? mainGlowShader : smallGlowShader);
        glowPaint.setAlpha(alpha);
        canvas.save();
        canvas.translate(x, y);
        canvas.drawCircle(0f, 0f, main ? radius : radius * 0.65f, glowPaint);

        // Anamorfik yatay mercek parlamasi
        if (main && intensity > 0.35f) {
            flarePaint.setColor(0xFFBAE6FD);
            flarePaint.setAlpha((int) (145 * intensity));
            float fw = radius * (1.5f + 0.6f * intensity);
            float fh = Math.max(2f, radius * 0.045f);
            canvas.drawOval(-fw, -fh, fw, fh, flarePaint);
        }
        canvas.restore();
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
        viewAlpha = Math.max(0f, Math.min(1f, viewAlpha));

        bgPaint.setAlpha((int) (255 * viewAlpha));
        canvas.drawRect(0f, 0f, w, h, bgPaint);

        float t = elapsed / (float) TOTAL_MS;
        // Yavasca sola (-6.5 deg) sonra saga (+5.0 deg) yumusak 3D donus
        float yawDeg = (float) Math.sin(t * Math.PI * 1.35f - 0.55f) * 6.2f;
        float zoom = 0.96f + 0.06f * t;

        if (bmp != null && !bmp.isRecycled()) {
            float bw = bmp.getWidth();
            float bh = bmp.getHeight();
            float fitScale = Math.max(w / bw, h / bh) * zoom;
            float dw = bw * fitScale;
            float dh = bh * fitScale;
            float left = (w - dw) * 0.5f;
            float top = (h - dh) * 0.44f;
            dstRect.set(left, top, left + dw, top + dh);

            camera.save();
            camera.setLocation(0f, 0f, -32f);
            camera.rotateY(yawDeg);
            camera.getMatrix(camMatrix);
            camera.restore();

            float cx = w * 0.5f;
            float cy = h * 0.48f;
            camMatrix.preTranslate(-cx, -cy);
            camMatrix.postTranslate(cx, cy);

            canvas.save();
            canvas.concat(camMatrix);

            imgPaint.setAlpha((int) (255 * viewAlpha));
            canvas.drawBitmap(bmp, null, dstRect, imgPaint);

            // Far yakip sondurme (araba ile birlikte 3D doner)
            float hl = headlightPulse(elapsed) * viewAlpha;
            if (hl > 0.01f) {
                float glowR = dw * 0.115f;
                ensureGlowShaders(glowR);

                drawLight(canvas, left + dw * HL_LEFT_X, top + dh * HL_LEFT_Y, glowR, hl, true);
                drawLight(canvas, left + dw * HL_RIGHT_X, top + dh * HL_RIGHT_Y, glowR * 0.78f, hl * 0.88f, true);
                drawLight(canvas, left + dw * FOG_LEFT_X, top + dh * FOG_LEFT_Y, glowR * 0.62f, hl * 0.72f, false);
            }
            canvas.restore();
        }

        float d = getResources().getDisplayMetrics().density;
        float barW = Math.min(w * 0.40f, 300f * d);
        float barH = 3.5f * d;
        float barX = (w - barW) * 0.5f;
        float barY = h - 44f * d;

        titlePaint.setAlpha((int) (255 * viewAlpha));
        subPaint.setAlpha((int) (215 * viewAlpha));
        trackPaint.setAlpha((int) (55 * viewAlpha));
        barPaint.setAlpha((int) (255 * viewAlpha));

        canvas.drawText("LEXUS RX300", w * 0.5f, barY - 28f * d, titlePaint);
        canvas.drawText("Sistem hazırlanıyor…", w * 0.5f, barY - 11f * d, subPaint);

        barRect.set(barX, barY, barX + barW, barY + barH);
        canvas.drawRoundRect(barRect, barH * 0.5f, barH * 0.5f, trackPaint);

        float fillW = barW * Math.min(1f, t / 0.88f);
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
