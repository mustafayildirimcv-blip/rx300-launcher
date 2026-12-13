package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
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
 * Açılış (≈3,6 sn). Araç fotoğrafı sabit durur; hareket eden yalnız ışık: araç karanlıktan belirir,
 * altında yumuşak ışık havuzu ve zeminde yansıması, gövdesinin üstünden ince bir parlama geçer,
 * tekerleklerin altında zeminde kalın "RX 300" yazısı; sonra solar.
 * Açılış her zaman gece renginde (sinematik); bitince ana ekran kendi paletiyle görünür.
 * Dokununca hemen kapanır.
 */
final class UfukIntro extends View {
    private static final long TOTAL = 3600, FADE_OUT = 500;
    // fotoğrafta tekerleklerin yere değdiği yükseklik (0..1) ve aracın yatay kapsamı
    private static final float GROUND = 0.765f;

    private Bitmap car;
    private final long t0 = SystemClock.uptimeMillis();
    private boolean done;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint img = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF dst = new RectF();
    private final Typeface thin = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface bold = Typeface.create("sans-serif-medium", Typeface.BOLD);
    private Shader fade, floorFade;
    private int key;

    UfukIntro(Context c) {
        super(c);
        setClickable(true);
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            int id = c.getResources().getIdentifier("rx300_intro", "drawable", c.getPackageName());
            if (id != 0) car = BitmapFactory.decodeResource(c.getResources(), id, o);
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) finish();
        return true;
    }

    private static float seg(long ms, long a, long b) {
        if (ms <= a) return 0;
        if (ms >= b) return 1;
        float t = (ms - a) / (float) (b - a);
        return t * t * (3 - 2 * t);          // yumuşak başlayıp yumuşak biten
    }

    @Override
    protected void onDraw(Canvas c) {
        long ms = SystemClock.uptimeMillis() - t0;
        if (ms >= TOTAL) {
            finish();
            return;
        }
        int w = getWidth(), h = getHeight();
        if (w == 0) {
            postInvalidateOnAnimation();
            return;
        }
        Ufuk.Pal pl = Ufuk.NIGHT;
        float u = Math.min(w / 1280f, h / 720f);
        float hz = h * 0.66f;
        float all = ms > TOTAL - FADE_OUT ? (TOTAL - ms) / (float) FADE_OUT : 1f;
        int A = Math.round(255 * all);

        // zemin
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ufuk.alpha(0xFF000000, A));
        c.drawRect(0, 0, w, h, p);

        // zeminde aracın altında yumuşak ışık havuzu
        float pool = seg(ms, 500, 1600) * all;
        if (pool > 0) {
            RadialGradient pg = new RadialGradient(w / 2f, hz, w * 0.4f, new int[]{Ufuk.alpha(0xFF6E8CB4, (int) (90 * pool)), 0x006E8CB4}, null, Shader.TileMode.CLAMP);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(1f, 0.16f, w / 2f, hz);
            pg.setLocalMatrix(m);
            p.setShader(pg);
            c.drawRect(0, hz - w * 0.1f, w, hz + w * 0.1f, p);
            p.setShader(null);
        }

        // araç: sabit, karanlıktan belirir; zeminde yansıması
        float carA = seg(ms, 350, 1500) * all;
        if (car != null && carA > 0) {
            float iw = Math.min(w * 0.82f, 1050 * u), ih = iw * car.getHeight() / car.getWidth();
            float top = hz - ih * GROUND;
            dst.set((w - iw) / 2f, top, (w + iw) / 2f, top + ih);
            img.setAlpha(Math.round(255 * carA));
            c.save();
            c.clipRect(0, 0, w, hz + 2 * u);
            c.drawBitmap(car, null, dst, img);
            // fotoğrafın kenarları siyaha erisin (stüdyo arka planı tam siyah değil)
            float ew = dst.width() * 0.16f;
            p.setShader(new LinearGradient(dst.left, 0, dst.left + ew, 0, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(dst.left - 1, dst.top, dst.left + ew, dst.bottom, p);
            p.setShader(new LinearGradient(dst.right - ew, 0, dst.right, 0, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
            c.drawRect(dst.right - ew, dst.top, dst.right + 1, dst.bottom, p);
            p.setShader(new LinearGradient(0, dst.top, 0, dst.top + dst.height() * 0.18f, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(dst.left, dst.top - 1, dst.right, dst.top + dst.height() * 0.18f, p);
            p.setShader(null);
            c.restore();
            // yansıma: ufka göre aynalanmış, aşağı doğru sönen
            c.save();
            c.clipRect(0, hz, w, h);
            c.translate(0, 2 * hz);
            c.scale(1, -1);
            img.setAlpha(Math.round(70 * carA));
            c.drawBitmap(car, null, dst, img);
            c.restore();
            int k = (w * 31) ^ h;
            if (floorFade == null || k != key) {
                key = k;
                floorFade = new LinearGradient(0, hz, 0, hz + (h - hz) * 0.7f, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP);
            }
            p.setShader(floorFade);
            p.setAlpha(A);
            c.drawRect(0, hz, w, h, p);
            p.setShader(null);
            p.setAlpha(255);
        }

        // aracın üstünden soldan sağa geçen ince parlama (gövdede ışık yansıması gibi)
        float sweep = seg(ms, 1400, 2700);
        if (car != null && sweep > 0 && sweep < 1 && !dst.isEmpty()) {
            float x = dst.left + dst.width() * (sweep * 1.2f - 0.1f);
            c.save();
            c.clipRect(dst.left, dst.top, dst.right, hz);
            p.setShader(new LinearGradient(x - 90 * u, 0, x + 90 * u, 0, new int[]{0x00FFFFFF, Ufuk.alpha(0xFFFFFFFF, (int) (70 * all)), 0x00FFFFFF},
                    null, Shader.TileMode.CLAMP));
            c.rotate(18, x, (dst.top + hz) / 2f);
            c.drawRect(x - 90 * u, dst.top - 200 * u, x + 90 * u, hz + 200 * u, p);
            p.setShader(null);
            c.restore();
        }

        // yazı: tekerleklerin altında, zeminde; kalın ve geniş aralıklı, şampanya tonunda
        float txt = seg(ms, 1500, 2400) * all;
        if (txt > 0) {
            float ty = hz + 118 * u;
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(bold);
            p.setTextSize(84 * u);
            p.setLetterSpacing(0.42f);
            // yumuşak gölge
            p.setShader(null);
            p.setColor(Ufuk.alpha(0xFF000000, (int) (160 * txt)));
            c.drawText("RX 300", w / 2f + 2 * u, ty + 3 * u, p);
            p.setShader(new LinearGradient(0, ty - 64 * u, 0, ty, new int[]{0xFFFFFFFF, 0xFFE9DCC0, 0xFFC9B48A}, null, Shader.TileMode.CLAMP));
            p.setAlpha(Math.round(255 * txt));
            c.drawText("RX 300", w / 2f, ty, p);
            p.setShader(null);
            p.setAlpha(255);
            // altında ince çizgi, yazının yarısı kadar
            float lw = 120 * u * txt;
            p.setColor(Ufuk.alpha(0xFFC9B48A, (int) (180 * txt)));
            c.drawRect(w / 2f - lw, ty + 26 * u, w / 2f + lw, ty + 26 * u + Math.max(1, u), p);
            p.setLetterSpacing(0f);
        }
        postInvalidateOnAnimation();
    }

    void finish() {
        if (done) return;
        done = true;
        ViewParent vp = getParent();
        if (vp instanceof ViewGroup) ((ViewGroup) vp).removeView(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (car != null) {
            car.recycle();
            car = null;
        }
    }
}
