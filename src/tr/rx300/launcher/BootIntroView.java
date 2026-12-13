package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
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
 * 3.8 saniyelik OEM luks kokpit acilis animasyonu (2004 Lexus RX300 Gold).
 * - Sinematik dolly-in + yumusak yatay suzulme (perspektifi bozmadan)
 * - Amber park karsilamasi + cift Xenon/LED far parlama ve zemin isik havuzu
 * - Merkezden iki yana acilan sampanya-altin Lexus hairline cizgisi
 */
public final class BootIntroView extends View {

    private static final long TOTAL_MS = 3800L;
    private static final long FADE_IN_MS = 500L;
    private static final long FADE_OUT_MS = 450L;

    // rx300_intro.jpg (2004 RX300 Gold) uzerindeki far koordinatlari (0..1)
    private static final float HL_MAIN_X = 0.625f;
    private static final float HL_MAIN_Y = 0.495f;
    private static final float HL_AMBER_X = 0.592f;
    private static final float HL_AMBER_Y = 0.480f;
    private static final float HL_FAR_X = 0.848f;
    private static final float HL_FAR_Y = 0.492f;
    private static final float FOG_X = 0.622f;
    private static final float FOG_Y = 0.635f;

    private Bitmap bmp;
    private final long startMs;
    private boolean finished;

    private final Paint bgPaint = new Paint();
    private final Paint imgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flarePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint brandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint modelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF dstRect = new RectF();
    private final Path beamPath = new Path();

    private float cachedGlowR = -1f;
    private RadialGradient xenonShader;
    private RadialGradient amberShader;
    private RadialGradient poolShader;

    public BootIntroView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
        bmp = BitmapFactory.decodeResource(context.getResources(), context.getResources().getIdentifier("rx300_intro", "drawable", context.getPackageName()), opts);

        bgPaint.setColor(0xFF000000);

        PorterDuffXfermode screenMode = new PorterDuffXfermode(PorterDuff.Mode.SCREEN);
        glowPaint.setXfermode(screenMode);
        flarePaint.setXfermode(screenMode);
        beamPaint.setXfermode(screenMode);

        float d = context.getResources().getDisplayMetrics().density;
        brandPaint.setColor(0xFFF5EFE0);
        brandPaint.setTextAlign(Paint.Align.CENTER);
        brandPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        brandPaint.setTextSize(20f * d);
        brandPaint.setLetterSpacing(0.45f);

        modelPaint.setColor(0xFFD4B46A);
        modelPaint.setTextAlign(Paint.Align.CENTER);
        modelPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        modelPaint.setTextSize(11.5f * d);
        modelPaint.setLetterSpacing(0.32f);

        linePaint.setColor(0xFFE2C478);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeWidth(1.6f * d);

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

    /** Park lambasi (amber) egrisi: erken yanar, xenon yaninca hafifler. */
    private static float amberPulse(long ms) {
        if (ms < 180L) return 0f;
        if (ms < 520L) return (ms - 180L) / 340f;
        if (ms < 2800L) return 0.75f;
        if (ms < 3350L) return 0.75f * (1f - (ms - 2800L) / 550f);
        return 0f;
    }

    /** Cift Xenon/LED karsilama parlama egrisi (0..1). */
    private static float xenonPulse(long ms) {
        if (ms < 520L) return 0f;
        if (ms < 820L) {
            float p = (ms - 520L) / 300f;
            return (float) Math.sin(p * Math.PI) * 0.88f;
        }
        if (ms < 940L) return 0.06f;
        if (ms < 1500L) {
            float p = (ms - 940L) / 560f;
            return 0.06f + 0.94f * (float) Math.sin(Math.min(1f, p) * Math.PI * 0.5f);
        }
        if (ms < 2750L) {
            float p = (ms - 1500L) / 1250f;
            return 0.90f + 0.10f * (float) Math.sin(p * Math.PI * 2f);
        }
        if (ms < 3350L) {
            return Math.max(0f, 1f - (ms - 2750L) / 600f);
        }
        return 0f;
    }

    private void ensureShaders(float r) {
        if (Math.abs(r - cachedGlowR) < 1f && xenonShader != null) return;
        cachedGlowR = r;
        xenonShader = new RadialGradient(
                0f, 0f, r,
                new int[]{0xFFFFFFFF, 0xFFF5FAFF, 0x88BFDFFF, 0x0088C8FF},
                new float[]{0f, 0.20f, 0.50f, 1f},
                Shader.TileMode.CLAMP);
        amberShader = new RadialGradient(
                0f, 0f, r * 0.55f,
                new int[]{0xEEFFE4A0, 0x99F59E0B, 0x00F59E0B},
                new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP);
        poolShader = new RadialGradient(
                0f, 0f, r * 2.2f,
                new int[]{0x38FFF8E7, 0x18CBE4FF, 0x00000000},
                new float[]{0f, 0.48f, 1f},
                Shader.TileMode.CLAMP);
    }

    private void drawXenon(Canvas canvas, float x, float y, float radius, float intensity) {
        if (intensity <= 0.01f) return;
        glowPaint.setShader(xenonShader);
        glowPaint.setAlpha((int) (255 * Math.min(1f, intensity)));
        canvas.save();
        canvas.translate(x, y);
        canvas.drawCircle(0f, 0f, radius, glowPaint);

        // Ince yatay anamorfik mercek isigi
        if (intensity > 0.30f) {
            flarePaint.setColor(0xFFE6F3FF);
            flarePaint.setAlpha((int) (135 * intensity));
            float fw = radius * (1.65f + 0.55f * intensity);
            float fh = Math.max(1.8f, radius * 0.038f);
            canvas.drawOval(-fw, -fh, fw, fh, flarePaint);
        }
        canvas.restore();
    }

    private void drawAmber(Canvas canvas, float x, float y, float radius, float intensity) {
        if (intensity <= 0.01f) return;
        glowPaint.setShader(amberShader);
        glowPaint.setAlpha((int) (220 * Math.min(1f, intensity)));
        canvas.save();
        canvas.translate(x, y);
        canvas.drawCircle(0f, 0f, radius * 0.55f, glowPaint);
        canvas.restore();
    }

    private void drawBeam(Canvas canvas, float x, float y, float dw, float dh, float intensity) {
        if (intensity <= 0.05f) return;
        beamPaint.setColor(0xFFE6F2FF);
        beamPaint.setAlpha((int) (22 * intensity));
        beamPath.reset();
        beamPath.moveTo(x, y);
        beamPath.lineTo(x + dw * 0.22f, y + dh * 0.25f);
        beamPath.lineTo(x - dw * 0.03f, y + dh * 0.27f);
        beamPath.close();
        canvas.drawPath(beamPath, beamPaint);

        // Zemin onune dusen yumusak isik havuzu
        glowPaint.setShader(poolShader);
        glowPaint.setAlpha((int) (180 * intensity));
        canvas.save();
        canvas.translate(x + dw * 0.08f, y + dh * 0.23f);
        canvas.scale(1.8f, 0.36f);
        canvas.drawCircle(0f, 0f, cachedGlowR * 1.4f, glowPaint);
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
        // Cubic ease-out sinematik dolly-in + yumusak suzulme
        float inv = 1f - t;
        float easeOut = 1f - inv * inv * inv;
        float d = getResources().getDisplayMetrics().density;

        float zoom = 0.965f + 0.060f * easeOut;
        float panX = (-14f + 26f * easeOut) * d;

        if (bmp != null && !bmp.isRecycled()) {
            float bw = bmp.getWidth();
            float bh = bmp.getHeight();
            float fitScale = Math.min(w * 0.92f / bw, h * 0.80f / bh) * zoom;
            float dw = bw * fitScale;
            float dh = bh * fitScale;
            float left = (w - dw) * 0.5f + panX;
            float top = (h - dh) * 0.41f;
            dstRect.set(left, top, left + dw, top + dh);

            imgPaint.setAlpha((int) (255 * viewAlpha));
            canvas.drawBitmap(bmp, null, dstRect, imgPaint);

            float amb = amberPulse(elapsed) * viewAlpha;
            float xen = xenonPulse(elapsed) * viewAlpha;
            float glowR = dw * 0.095f;
            ensureShaders(glowR);

            float mx = left + dw * HL_MAIN_X;
            float my = top + dh * HL_MAIN_Y;
            float fx = left + dw * HL_FAR_X;
            float fy = top + dh * HL_FAR_Y;

            drawBeam(canvas, mx, my, dw, dh, xen);
            drawAmber(canvas, left + dw * HL_AMBER_X, top + dh * HL_AMBER_Y, glowR, amb);
            drawXenon(canvas, mx, my, glowR, xen);
            drawXenon(canvas, fx, fy, glowR * 0.72f, xen * 0.86f);
            drawXenon(canvas, left + dw * FOG_X, top + dh * FOG_Y, glowR * 0.56f, xen * 0.70f);
        }

        // Alt kisim: merkezden iki yana acilan sampanya-altin Lexus hairline + zarif tipografi
        float lineHalfMax = Math.min(w * 0.16f, 125f * d);
        float lineGrow = Math.min(1f, elapsed / 1100f);
        float lineEase = 1f - (1f - lineGrow) * (1f - lineGrow);
        float lineY = h - 40f * d;

        brandPaint.setAlpha((int) (245 * viewAlpha));
        modelPaint.setAlpha((int) (220 * viewAlpha));
        linePaint.setAlpha((int) (210 * viewAlpha));

        canvas.drawText("LEXUS", w * 0.5f, lineY - 22f * d, brandPaint);
        canvas.drawLine(w * 0.5f - lineHalfMax * lineEase, lineY - 12f * d,
                w * 0.5f + lineHalfMax * lineEase, lineY - 12f * d, linePaint);
        canvas.drawText("RX 300", w * 0.5f, lineY + 5f * d, modelPaint);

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
