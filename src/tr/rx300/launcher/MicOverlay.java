package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * Sesli komut dinlenirken ekranın tam ortasında mikrofon. Her uygulamanın (harita, seyir sayfası) üstünde görünür,
 * dokunmayı engellemez. Halka mikrofon ses seviyesiyle büyür: konuştuğunu duyduğu görülür.
 */
final class MicOverlay {
    static final int SIZE = 168;
    private static final long MAX_SHOW_MS = 10000;

    /** Mikrofon ses seviyesi 0..1 (Vosk okuma döngüsü ya da Google onRmsChanged yazar). */
    static volatile float level;

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private MicView view;
    private boolean shown;
    private String label = "";
    /** 0 = dinliyor, 1 = anlaşıldı (yeşil ✓), 2 = anlaşılmadı (kırmızı ✕). */
    private int mode;

    MicOverlay(Context c) {
        ctx = c.getApplicationContext();
    }

    private final Runnable autoHide = new Runnable() {
        @Override
        public void run() {
            hide();
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!shown || view == null) return;
            view.invalidate();
            h.postDelayed(this, 50);
        }
    };

    /** Göster (zaten açıksa sadece yazıyı güncelle). */
    void show(String text) {
        mode = 0;
        label = text == null ? "" : text;
        h.removeCallbacks(autoHide);
        h.postDelayed(autoHide, MAX_SHOW_MS);
        if (shown) {
            if (view != null) view.invalidate();
            return;
        }
        try {
            if (view == null) view = new MicView(ctx);
            float d = ctx.getResources().getDisplayMetrics().density;
            int px = Math.round(SIZE * d);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(px * 3, Math.round(px * 1.22f),
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    android.graphics.PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.CENTER;
            lp.windowAnimations = 0;
            ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).addView(view, lp);
            shown = true;
            level = 0;
            h.post(tick);
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    /** Komut sonucu: kısa süre ✓ ya da ✕ ve komutun adı, sonra kaybolur. */
    void result(String text, boolean ok) {
        if (text != null && text.length() > 46) text = text.substring(0, 45) + "…";
        show(text);
        mode = ok ? 1 : 2;
        level = 0;
        h.removeCallbacks(autoHide);
        h.postDelayed(autoHide, ok ? 1500 : 1800);
        if (view != null) view.invalidate();
    }

    void hide() {
        h.removeCallbacks(autoHide);
        h.removeCallbacks(tick);
        if (!shown) return;
        shown = false;
        try {
            ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).removeView(view);
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    boolean isShown() {
        return shown;
    }

    private final class MicView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF r = new RectF();
        private float shown01;

        MicView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), s = getHeight() / 1.22f;
            float cx = w / 2f, cy = s / 2f;
            float base = s * 0.30f;
            // ses seviyesini yumuşat
            shown01 += (Math.min(1f, level) - shown01) * 0.35f;

            // seviye halkası
            p.setStyle(Paint.Style.FILL);
            int accent = mode == 1 ? 0xFF3DDC84 : 0xFFFF4D45;
            p.setColor((accent & 0x00FFFFFF) | 0x33000000);
            c.drawCircle(cx, cy, base + (mode == 0 ? s * 0.17f * shown01 : s * 0.06f) + s * 0.02f, p);
            // koyu cam daire
            p.setColor(0xE6161A22);
            c.drawCircle(cx, cy, base, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(s * 0.012f);
            p.setColor(accent);
            c.drawCircle(cx, cy, base, p);
            if (mode != 0) {
                p.setStrokeWidth(s * 0.035f);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                path.reset();
                if (mode == 1) {
                    path.moveTo(cx - s * 0.12f, cy + s * 0.01f);
                    path.lineTo(cx - s * 0.03f, cy + s * 0.10f);
                    path.lineTo(cx + s * 0.14f, cy - s * 0.09f);
                } else {
                    float k = s * 0.10f;
                    path.moveTo(cx - k, cy - k);
                    path.lineTo(cx + k, cy + k);
                    path.moveTo(cx + k, cy - k);
                    path.lineTo(cx - k, cy + k);
                }
                c.drawPath(path, p);
                drawLabel(c, cx, s);
                return;
            }

            // mikrofon
            float mw = s * 0.085f, mh = s * 0.20f, top = cy - s * 0.15f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            r.set(cx - mw, top, cx + mw, top + mh);
            c.drawRoundRect(r, mw, mw, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(s * 0.022f);
            p.setStrokeCap(Paint.Cap.ROUND);
            float ar = s * 0.13f, acy = top + mh * 0.55f;
            r.set(cx - ar, acy - ar, cx + ar, acy + ar);
            path.reset();
            path.addArc(r, 10, 160);
            c.drawPath(path, p);
            c.drawLine(cx, acy + ar, cx, acy + ar + s * 0.06f, p);
            c.drawLine(cx - s * 0.06f, acy + ar + s * 0.06f, cx + s * 0.06f, acy + ar + s * 0.06f, p);

            drawLabel(c, cx, s);
        }

        private void drawLabel(Canvas c, float cx, float s) {
            if (label.length() > 0) {
                p.setStyle(Paint.Style.FILL);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(s * 0.11f);
                float ty = s + s * 0.15f;
                float tw = p.measureText(label) + s * 0.14f;
                p.setColor(0xE6161A22);
                r.set(cx - tw / 2, ty - s * 0.12f, cx + tw / 2, ty + s * 0.05f);
                c.drawRoundRect(r, s * 0.085f, s * 0.085f, p);
                p.setColor(0xFFFFFFFF);
                c.drawText(label, cx, ty, p);
            }
        }
    }
}
