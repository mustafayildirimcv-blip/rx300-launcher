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
 * Ufuk tasarımına uygun açılış (≈3,6 sn). Araç fotoğrafı sabit durur; hareket eden yalnız ışık:
 * ufuk çizgisi ortadan iki yana çizilir, araç karanlıktan belirir, zeminde yansıması ve perspektif
 * ızgara açılır, ufuk boyunca bir ışık süzülür, üstte ince "RX 300" ve saate göre selam; sonra solar.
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

        // perspektif ızgara (ufkun altında açılır)
        float g = seg(ms, 900, 2000) * all;
        if (g > 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, u));
            float vx = w / 2f;
            for (int i = -14; i <= 14; i++) {
                p.setColor(Ufuk.alpha(pl.acc, (int) (46 * g)));
                c.drawLine(vx + i * w * 0.0047f, hz, vx + i * w * 0.11f, h, p);
            }
            for (int k = 1; k <= 12; k++) {
                float t = k / 12f;
                float y = hz + (h - hz) * (float) Math.pow(t, 2.2);
                p.setColor(Ufuk.alpha(pl.acc, (int) ((18 + 50 * t) * g)));
                c.drawLine(0, y, w, y, p);
            }
            p.setStyle(Paint.Style.FILL);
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

        // ufuk çizgisi: ortadan iki yana çizilir, sonra parlar
        float line = seg(ms, 0, 900);
        float half = w / 2f * line;
        p.setColor(Ufuk.alpha(pl.acc, (int) (200 * all)));
        c.drawRect(w / 2f - half, hz - Math.max(1, u * 0.6f), w / 2f + half, hz + Math.max(1, u * 0.6f), p);
        float glowA = seg(ms, 600, 1400) * all;
        if (glowA > 0) {
            if (fade == null || key != ((w * 31) ^ h)) {
                fade = new RadialGradient(0, 0, 1, new int[]{Ufuk.alpha(0xFF50AAFF, 0x90), 0x0050AAFF}, null, Shader.TileMode.CLAMP);
            }
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(w * 0.45f, w * 0.05f);
            m.postTranslate(w / 2f, hz);
            fade.setLocalMatrix(m);
            p.setShader(fade);
            p.setAlpha(Math.round(255 * glowA));
            c.drawRect(0, hz - w * 0.06f, w, hz + w * 0.06f, p);
            p.setShader(null);
            p.setAlpha(255);
        }
        // ufuk boyunca süzülen ışık
        float sweep = seg(ms, 1300, 2600);
        if (sweep > 0 && sweep < 1) {
            float x = -w * 0.1f + w * 1.2f * sweep;
            RadialGradient sg = new RadialGradient(x, hz, 160 * u, new int[]{Ufuk.alpha(0xFFFFFFFF, (int) (200 * all)), 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(1f, 0.08f, x, hz);
            sg.setLocalMatrix(m);
            p.setShader(sg);
            c.drawRect(x - 170 * u, hz - 20 * u, x + 170 * u, hz + 20 * u, p);
            p.setShader(null);
        }

        // yazılar
        float txt = seg(ms, 1500, 2300) * all;
        if (txt > 0) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(thin);
            p.setTextSize(64 * u);
            p.setLetterSpacing(0.35f);
            p.setColor(Ufuk.alpha(pl.txt, (int) (240 * txt)));
            float ty = Math.max(84 * u, (dst.isEmpty() ? hz * 0.4f : dst.top + (dst.height() * 0.12f)));
            c.drawText("RX 300", w / 2f, ty, p);
            p.setLetterSpacing(0.08f);
            p.setTypeface(light);
            p.setTextSize(20 * u);
            p.setColor(Ufuk.alpha(pl.dim, (int) (230 * txt)));
            c.drawText(greeting(), w / 2f, ty + 40 * u, p);
            p.setLetterSpacing(0f);
        }
        postInvalidateOnAnimation();
    }

    private static String greeting() {
        int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        if (hr >= 5 && hr < 11) return "Günaydın";
        if (hr >= 11 && hr < 18) return "İyi günler";
        if (hr >= 18 && hr < 23) return "İyi akşamlar";
        return "İyi geceler";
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
