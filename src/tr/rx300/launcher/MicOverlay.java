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

    private boolean demoLv;
    private final Runnable demoTick = new Runnable() {
        @Override
        public void run() {
            if (!demoLv) return;
            level = 0.25f + 0.75f * (float) Math.abs(Math.sin(SystemClock.uptimeMillis() / 140.0) * Math.sin(SystemClock.uptimeMillis() / 390.0));
            h.postDelayed(this, 60);
        }
    };

    /** Tanıtım modu: sanki konuşuluyormuş gibi ses seviyesi. */
    void demoLevel(boolean on) {
        demoLv = on;
        h.removeCallbacks(demoTick);
        if (on) h.post(demoTick);
        else level = 0;
    }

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
            hint = ok ? "" : "tekrar dene";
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
            boolean uf = Ufuk.enabled(ctx);
            android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            int sw = Math.max(dm.widthPixels, dm.heightPixels), sh = Math.min(dm.widthPixels, dm.heightPixels);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    uf ? WindowManager.LayoutParams.MATCH_PARENT : Math.round(MicArt.W * d),
                    uf ? Math.round(sh * (UfukHome.HZ + 50) / 720f) : Math.round(MicArt.H * d),
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    android.graphics.PixelFormat.TRANSLUCENT);
            lp.gravity = uf ? Gravity.TOP : Gravity.CENTER;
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
            if (Ufuk.enabled(getContext())) drawUfuk(c);
            else art.draw(c, getWidth(), getHeight(), mode, level, label, hint, SystemClock.uptimeMillis());
        }

        private final UfukArt ua = new UfukArt();
        private final android.graphics.Path wave = new android.graphics.Path();
        private float lv;

        /** Ufuk tasarımı: gökyüzünde söylenen söz, ufuk çizgisi sesle dalgalanır (anlaşıldı: yeşil, anlaşılmadı: kırmızı). */
        private void drawUfuk(Canvas c) {
            int w = getWidth(), h = getHeight();
            float u = w / 1280f, hz = UfukHome.HZ * u;
            ua.prepare(getContext(), w, Math.round(720 * u), hz, mode == 1 ? 0xFF22C55E : mode == 2 ? 0xFFEF4444 : 0);
            Ufuk.Pal pl = ua.pal;
            android.graphics.Paint p = ua.p;
            ua.sky(c, w, h, hz);
            // altta yumuşak geçiş (harita görünmeye devam eder)
            p.setShader(new android.graphics.LinearGradient(0, hz, 0, h, ua.ground(), Ufuk.alpha(ua.ground(), 0), android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, hz, w, h, p);
            p.setShader(null);
            lv += (Math.min(1f, Math.max(0f, level)) - lv) * 0.3f;
            float sec = SystemClock.uptimeMillis() / 1000f;
            int col = mode == 1 ? 0xFF22C55E : mode == 2 ? Ufuk.RED : pl.acc;
            float amp = (mode == 0 ? 8 + 46 * lv : mode == 3 ? 4 : 2) * u;
            wave.rewind();
            for (int x = 0; x <= w; x += Math.max(2, Math.round(4 * u))) {
                double fx = (x - w / 2f) / (360 * u);
                float y = hz + (float) (Math.sin(x / (38 * u) + sec * 5) * Math.sin(x / (170 * u) - sec * 1.3) * amp * Math.exp(-fx * fx));
                if (x == 0) wave.moveTo(x, y);
                else wave.lineTo(x, y);
            }
            ua.stroke(Ufuk.alpha(col, 0x50), 10 * u);
            c.drawPath(wave, p);
            ua.stroke(col, 2.2f * u);
            c.drawPath(wave, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            String s = label == null ? "" : label;
            float ts = 64 * u;
            while (ua.width(s, ts, ua.thin) > w - 160 * u && ts > 28 * u) ts -= 2 * u;
            ua.text(c, s, w / 2f, 110 * u, ts, ua.thin, pl.txt, android.graphics.Paint.Align.CENTER);
            String hn = mode == 0 ? "dinliyorum…" : mode == 3 ? "hazırlanıyor…" : (hint == null ? "" : hint);
            if (!hn.isEmpty()) ua.text(c, ua.fit(hn, w - 200 * u, 18 * u, ua.light), w / 2f, 152 * u, 18 * u, ua.light, pl.dim, android.graphics.Paint.Align.CENTER);
            if (mode == 0 && hint != null && !hint.isEmpty())
                ua.text(c, hint, w / 2f, hz + 40 * u, 15 * u, ua.light, pl.faint, android.graphics.Paint.Align.CENTER);
        }
    }
}
