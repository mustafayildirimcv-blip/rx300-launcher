package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * Sesli komut dinlenirken ekranın ortasında koyu cam kart (çizim: MicArt). Her uygulamanın üstünde görünür,
 * dokunmayı engellemez. Küre mikrofon ses seviyesiyle nefes alır; anlaşılan söz kartta tırnak içinde yazar.
 */
final class MicOverlay {
    private static final long MAX_SHOW_MS = 10000;

    /** Mikrofon ses seviyesi 0..1 (Vosk okuma döngüsü ya da Google onRmsChanged yazar). */
    static volatile float level;

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final MicArt art = new MicArt();
    private MicView view;
    private boolean shown;
    private String label = "", hint = "";
    /** Anlaşılan söz (komut sonucu kartında başlık olur). */
    private String heard;
    /** 0 dinliyor, 1 anlaşıldı, 2 anlaşılmadı, 3 hazırlanıyor. */
    private int mode;
    /** Uyandırma kelimesiyle dinleme açık mı (ipucu yazısı için). */
    static volatile boolean wakeOn;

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
            h.postDelayed(this, 40);
        }
    };

    /** Dinliyor / hazırlanıyor kartı (zaten açıksa sadece yazıyı günceller). */
    void show(String text) {
        boolean prep = text != null && text.startsWith("Hazırlanıyor");
        mode = prep ? 3 : 0;
        heard = null;
        label = text == null ? "" : text;
        hint = prep ? "ses modeli açılıyor" : "örnek: “klimayı kapat”, “eve git”";
        open(MAX_SHOW_MS);
    }

    /** Anlaşılan söz: komutun sonucu gelene kadar kartta tırnak içinde görünür. */
    void heard(String phrase) {
        heard = phrase == null || phrase.isEmpty() ? null : Character.toUpperCase(phrase.charAt(0)) + phrase.substring(1);
        if (heard == null) return;
        mode = 1;
        label = "“" + heard + "”";
        hint = "";
        level = 0;
        open(2500);
    }

    /** Komut sonucu: ✓ ya da ✕; anlaşılan söz başlıkta, cevap altta. */
    void result(String text, boolean ok) {
        if (text != null && text.length() > 46) text = text.substring(0, 45) + "…";
        mode = ok ? 1 : 2;
        level = 0;
        if (ok && heard != null) {
            label = "“" + heard + "”";
            hint = text == null || text.equalsIgnoreCase(heard) ? "" : text;
        } else {
            label = text == null ? "" : text;
            hint = ok ? "" : (wakeOn ? "tekrar “" + OfflineVoice.get(ctx).wakeLabel() + "” de" : "tekrar dene");
        }
        open(ok ? 1800 : 2000);
    }

    private void open(long hideAfter) {
        h.removeCallbacks(autoHide);
        h.postDelayed(autoHide, hideAfter);
        if (shown) {
            if (view != null) view.invalidate();
            return;
        }
        try {
            if (view == null) view = new MicView(ctx);
            float d = ctx.getResources().getDisplayMetrics().density;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(Math.round(MicArt.W * d), Math.round(MicArt.H * d),
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    android.graphics.PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.CENTER;
            lp.windowAnimations = android.R.style.Animation_Toast;
            ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).addView(view, lp);
            shown = true;
            level = 0;
            h.post(tick);
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    void hide() {
        h.removeCallbacks(autoHide);
        h.removeCallbacks(tick);
        heard = null;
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
        MicView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            art.draw(c, getWidth(), getHeight(), mode, level, label, hint, SystemClock.uptimeMillis());
        }
    }
}
