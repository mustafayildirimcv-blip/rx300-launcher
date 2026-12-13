package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

/**
 * Açılış (≈4 sn), dağ yolundaki RX300 fotoğrafıyla:
 *  1) karanlıkta ortadan yanlara ince bir ufuk çizgisi çizilir,
 *  2) çizgi ikiye ayrılıp yukarı ve aşağı açılır, fotoğraf bu "ufuk" aralığından belirir,
 *  3) farlar yumuşakça yanar,
 *  4) sona doğru ana ekrana erir.
 * Bütün süre boyunca fotoğraf fark edilmeyecek kadar yavaş yakınlaşır. Yazı yok. Dokununca kapanır.
 */
final class UfukIntro extends View {
    private static final long TOTAL = 4000, FADE_OUT = 650;
    // farların fotoğraftaki yeri (0..1)
    private static final float[][] LAMPS = {{0.4222f, 0.4995f}, {0.6250f, 0.4995f}};
    private static final int LINE = 0xFF8EC5FF;

    private Bitmap photo;
    private final long t0 = SystemClock.uptimeMillis();
    private boolean done;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint img = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF dst = new RectF();
    private final Matrix m = new Matrix();
    private Shader vignette, lamp;
    private int key;

    UfukIntro(Context c) {
        super(c);
        setClickable(true);
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            int id = c.getResources().getIdentifier("ufuk_intro", "drawable", c.getPackageName());
            if (id == 0) id = c.getResources().getIdentifier("rx300_intro", "drawable", c.getPackageName());
            if (id != 0) photo = BitmapFactory.decodeResource(c.getResources(), id, o);
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) finish();
        return true;
    }

    /** a..b arasında 0→1, yumuşak başlayıp yumuşak biter. */
    private static float seg(long ms, long a, long b) {
        if (ms <= a) return 0;
        if (ms >= b) return 1;
        float t = (ms - a) / (float) (b - a);
        return t * t * (3 - 2 * t);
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
        float u = Math.min(w / 1280f, h / 720f);
        float all = ms > TOTAL - FADE_OUT ? seg(TOTAL - ms, 0, FADE_OUT) : 1f;   // sonda ana ekrana erir
        int A = Math.round(255 * all);
        float cy = h * 0.5f;

        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ufuk.alpha(0xFF000000, A));
        c.drawRect(0, 0, w, h, p);

        // 1) ince ufuk çizgisi ortadan yanlara
        float grow = seg(ms, 200, 750);
        // 2) çizgi açılır: fotoğraf aralıktan belirir
        float open = seg(ms, 750, 1900);
        float half = open * (h / 2f + 2);

        if (photo != null && open > 0) {
            // ekranı dolduracak şekilde kırp, çok yavaş yakınlaş (1,07 → 1,0)
            float zoom = 1.07f - 0.07f * seg(ms, 0, TOTAL);
            float sc = Math.max(w / (float) photo.getWidth(), h / (float) photo.getHeight()) * zoom;
            float iw = photo.getWidth() * sc, ih = photo.getHeight() * sc;
            dst.set((w - iw) / 2f, (h - ih) / 2f, (w + iw) / 2f, (h + ih) / 2f);
            c.save();
            c.clipRect(0, cy - half, w, cy + half);
            // karanlıktan aydınlığa: açılırken fotoğraf da kararmış hâlden gelir
            float light = seg(ms, 750, 2300);
            img.setAlpha(Math.round(255 * all * (0.35f + 0.65f * light)));
            c.drawBitmap(photo, null, dst, img);
            prepare(w, h);
            p.setShader(vignette);
            p.setAlpha(Math.round(255 * all));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            p.setAlpha(255);

            // 3) farlar yanar: kısa bir parlama, sonra hafif kalıcı ışık
            float on = seg(ms, 1700, 2150), settle = seg(ms, 2150, 2900);
            float glow = on * (1f - 0.45f * settle) * all;
            if (glow > 0) {
                for (float[] l : LAMPS) {
                    float lx = dst.left + l[0] * iw, ly = dst.top + l[1] * ih;
                    float r = 120 * u * (0.7f + 0.3f * on) * zoom;
                    m.reset();
                    m.setScale(r, r * 0.55f);
                    m.postTranslate(lx, ly);
                    lamp.setLocalMatrix(m);
                    p.setShader(lamp);
                    p.setAlpha(Math.round(255 * glow));
                    c.drawRect(lx - r, ly - r, lx + r, ly + r, p);
                }
                p.setShader(null);
                p.setAlpha(255);
            }
            c.restore();
        }

        // çizgi(ler): önce tek çizgi, açılınca iki kenar olur ve kaybolur
        float lineA = grow * (1f - seg(ms, 1300, 1900)) * all;
        if (lineA > 0) {
            float hw = grow * w / 2f;
            drawLine(c, w / 2f - hw, w / 2f + hw, cy - half, lineA, u);
            if (half > 1) drawLine(c, 0, w, cy + half, lineA, u);
        }

        postInvalidateOnAnimation();
    }

    /** Işıltılı ince yatay çizgi (uçlara doğru sönen). */
    private void drawLine(Canvas c, float x0, float x1, float y, float a, float u) {
        if (x1 - x0 < 1) return;
        int core = Ufuk.alpha(LINE, Math.round(230 * a)), halo = Ufuk.alpha(LINE, Math.round(60 * a));
        p.setShader(new LinearGradient(x0, 0, x1, 0, new int[]{Ufuk.alpha(LINE, 0), halo, Ufuk.alpha(LINE, 0)}, null, Shader.TileMode.CLAMP));
        c.drawRect(x0, y - 7 * u, x1, y + 7 * u, p);
        p.setShader(new LinearGradient(x0, 0, x1, 0, new int[]{Ufuk.alpha(LINE, 0), core, Ufuk.alpha(LINE, 0)}, null, Shader.TileMode.CLAMP));
        c.drawRect(x0, y - Math.max(1, u), x1, y + Math.max(1, u), p);
        p.setShader(null);
    }

    private void prepare(int w, int h) {
        int k = (w * 31) ^ h;
        if (vignette != null && k == key) return;
        key = k;
        // kenarlarda hafif karartma: göz ortadaki araca gider
        vignette = new RadialGradient(w / 2f, h * 0.55f, Math.max(w, h) * 0.75f,
                new int[]{0x00000000, 0x00000000, 0x8C000000}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        // birim far ışığı (matrisle yerine taşınır): sıcak beyaz, yumuşak
        lamp = new RadialGradient(0, 0, 1, new int[]{0xE6FFF4DC, 0x66FFE2B0, 0x00FFE2B0}, new float[]{0f, 0.25f, 1f}, Shader.TileMode.CLAMP);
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
        if (photo != null) {
            photo.recycle();
            photo = null;
        }
    }
}
