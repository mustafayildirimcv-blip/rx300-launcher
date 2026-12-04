package tr.rx300.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.LruCache;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.io.File;
import java.util.HashSet;

/**
 * Ana ekrandaki harita: uygulamanın içinde çizilir (Organic Maps penceresi yok).
 * Kuzey yukarı; konumu takip eder, hıza göre yakınlaşır; park yerleri ve son hedef işaretli.
 * Veri: /sdcard/Android/data/tr.rx300.launcher/files/harita.bin (tools/mapgen.py).
 */
final class MapView extends View {
    interface Listener {
        void onNavigate(double lat, double lon, String name);

        void onFullMap();

        int coverBottom(View v);
    }

    static final float MIN_Z = 11f, MAX_Z = 18f;

    private final Listener ls;
    private MapData data;
    private final MapRender render = new MapRender();
    private MapRender.Style style = MapRender.DAY;
    /** Atılan karo bitmap'leri yeniden kullanılır (her karo için yeni bellek ayrılmaz). */
    private final java.util.ArrayDeque<Bitmap> pool = new java.util.ArrayDeque<>();
    private final LruCache<Long, Bitmap> tiles = new LruCache<Long, Bitmap>(64) {
        @Override
        protected void entryRemoved(boolean evicted, Long k, Bitmap old, Bitmap nw) {
            synchronized (pool) {
                if (old != null && old != nw && pool.size() < 12) pool.add(old);
            }
        }
    };
    private final HashSet<Long> pending = new HashSet<>();
    private volatile HashSet<Long> wanted = new HashSet<>();
    private final HandlerThread thread = new HandlerThread("harita");
    private final Handler bg;
    private final Handler ui = new Handler(Looper.getMainLooper());

    // görünüm durumu (dünya koordinatı 0..1)
    private double cx = MapData.mx(11.575), cy = MapData.my(48.137);
    private float zoom = 15f;
    private boolean follow = true;
    private long manualZoomUntil;
    // takip animasyonu
    private double ax0, ay0, ax1, ay1;
    private float az0, az1;
    private long animStart;
    private static final long ANIM = 900;
    private boolean animating;

    private android.location.Location loc;
    private float heading;
    private double destLat = Double.NaN, destLon;
    private String destName;
    private Object[] sel;     // seçili park yeri (ParkData satırı)
    private Object[][] pinRows = new Object[0][];
    private double[] pinX = new double[0], pinY = new double[0];   // park yerlerinin dünya koordinatı (bir kez hesaplanır)
    private final RectF bubble = new RectF();
    private long sunCheck;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final Path arrow = new Path();
    private final RectF btnPlus = new RectF(), btnMinus = new RectF(), btnCenter = new RectF(), btnFull = new RectF();
    private final GestureDetector gd;
    private final ScaleGestureDetector sgd;
    private int[] xy = new int[2];

    /** Ekran ölçeği (1280×720 ünitede 1): bütün piksel ölçüleri bununla çarpılır. */
    private final float d;

    MapView(Context c, Listener l) {
        super(c);
        ls = l;
        d = c.getResources().getDisplayMetrics().density;
        thread.start();
        bg = new Handler(thread.getLooper());
        bg.post(new Runnable() {
            @Override
            public void run() {
                ParkActivity.ensureData(getContext());
                Object[][] all = ParkData.all();
                final double[] px = new double[all.length], py = new double[all.length];
                for (int i = 0; i < all.length; i++) {
                    px[i] = MapData.mx((Double) all[i][5]);
                    py[i] = MapData.my((Double) all[i][4]);
                }
                final MapData d = MapData.open(dataFile(getContext()));
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        pinRows = all;
                        pinX = px;
                        pinY = py;
                        data = d;
                        tiles.evictAll();
                        invalidate();
                    }
                });
            }
        });
        gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                double ws = worldPx();
                cx += dx / ws;
                cy += dy / ws;
                follow = false;
                animating = false;
                invalidate();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                zoomAt(1f, e.getX(), e.getY());
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                tap(e.getX(), e.getY());
                return true;
            }
        });
        sgd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomAt((float) (Math.log(d.getScaleFactor()) / Math.log(2)), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        setClickable(true);
    }

    static File dataFile(Context c) {
        File f = new File(c.getExternalFilesDir(null), "harita.bin");
        if (f.isFile()) return f;
        File g = new File("/sdcard/rx300/harita.bin");
        return g.isFile() ? g : f;
    }

    // ---------------- dışarıdan

    void setLocation(android.location.Location l) {
        if (l == null) return;
        boolean first = loc == null;
        loc = l;
        if (l.hasBearing() && l.hasSpeed() && l.getSpeed() > 1.5f) heading = l.getBearing();
        long now = System.currentTimeMillis();
        if (now - sunCheck > 60000) {
            sunCheck = now;
            MapRender.Style s = Sun.night(l.getLatitude(), l.getLongitude(), now) ? MapRender.NIGHT : MapRender.DAY;
            if (s != style) {
                style = s;
                tiles.evictAll();
            }
        }
        if (follow) {
            float tz = zoom;
            if (now > manualZoomUntil) tz = MapData.autoZoom(l.hasSpeed() ? l.getSpeed() * 3.6f : 0);
            if (first) {
                cx = MapData.mx(l.getLongitude());
                cy = MapData.my(l.getLatitude());
                zoom = tz;
                invalidate();
            } else {
                double nx = MapData.mx(l.getLongitude()), ny = MapData.my(l.getLatitude());
                double moved = Math.hypot(nx - cx, ny - cy) * worldPx();
                if (moved < 1.5 && Math.abs(tz - zoom) < 0.01) invalidate();   // durunca boşuna çizim yapma
                else animateTo(nx, ny, tz);
            }
        } else invalidate();
    }

    void setDest(double lat, double lon, String name) {
        destLat = lat;
        destLon = lon;
        destName = name;
        invalidate();
    }

    void release() {
        tiles.evictAll();
        synchronized (pool) {
            pool.clear();
        }
    }

    // ---------------- hareket

    private double worldPx() {
        return MapRender.TS * d * Math.pow(2, zoom);
    }

    /** Konum işaretinin ekrandaki yeri: görünen alanın (klima panelinin üstü) ortası. */
    private float anchorY() {
        return (getHeight() - cover) / 2f;
    }

    private int cover;
    private final Path clip = new Path();
    private int clipW, clipH;

    private void zoomAt(float dz, float fx, float fy) {
        float nz = Math.max(MIN_Z, Math.min(MAX_Z, zoom + dz));
        double ws0 = worldPx();
        double wx = cx + (fx - getWidth() / 2f) / ws0, wy = cy + (fy - anchorY()) / ws0;
        zoom = nz;
        double ws1 = worldPx();
        if (!follow) {
            cx = wx - (fx - getWidth() / 2f) / ws1;
            cy = wy - (fy - anchorY()) / ws1;
        }
        animating = false;
        manualZoomUntil = System.currentTimeMillis() + 60000;
        invalidate();
    }

    private void animateTo(double x, double y, float z) {
        ax0 = cx; ay0 = cy; az0 = zoom;
        ax1 = x; ay1 = y; az1 = z;
        animStart = System.currentTimeMillis();
        animating = true;
        postInvalidateOnAnimation();
    }

    private void tap(float x, float y) {
        float lx = x / d, ly = y / d;          // düğme ve baloncuk dikdörtgenleri tasarım biriminde
        if (btnPlus.contains(lx, ly)) { zoomAt(1f, getWidth() / 2f, anchorY()); return; }
        if (btnMinus.contains(lx, ly)) { zoomAt(-1f, getWidth() / 2f, anchorY()); return; }
        if (btnFull.contains(lx, ly)) { ls.onFullMap(); return; }
        if (!follow && btnCenter.contains(lx, ly)) {
            follow = true;
            manualZoomUntil = 0;
            if (loc != null) animateTo(MapData.mx(loc.getLongitude()), MapData.my(loc.getLatitude()),
                    MapData.autoZoom(loc.hasSpeed() ? loc.getSpeed() * 3.6f : 0));
            invalidate();
            return;
        }
        if (sel != null && bubble.contains(lx, ly)) {
            Object[] r = sel;
            sel = null;
            invalidate();
            ls.onNavigate((Double) r[4], (Double) r[5], (String) r[1]);
            return;
        }
        // en yakın park işareti (28 px içinde)
        Object[] best = null;
        float bd = 28 * d * 28 * d;
        if (zoom >= 13.5f) {
            for (int i = 0; i < pinRows.length; i++) {
                float sx = sx(pinX[i]), sy = sy(pinY[i]);
                float q = (sx - x) * (sx - x) + (sy - y) * (sy - y);
                if (q < bd) { bd = q; best = pinRows[i]; }
            }
        }
        sel = best;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        sgd.onTouchEvent(e);
        if (!sgd.isInProgress()) gd.onTouchEvent(e);
        return true;
    }

    private float sx(double wx) {
        return (float) (getWidth() / 2f + (wx - cx) * worldPx());
    }

    private float sy(double wy) {
        return (float) (anchorY() + (wy - cy) * worldPx());
    }

    // ---------------- çizim

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0) return;
        if (animating) {
            float t = Math.min(1f, (System.currentTimeMillis() - animStart) / (float) ANIM);
            float e = t * (2 - t);
            cx = ax0 + (ax1 - ax0) * e;
            cy = ay0 + (ay1 - ay0) * e;
            zoom = az0 + (az1 - az0) * e;
            if (t < 1f) postInvalidateDelayed(33);   // takipte ~30 kare/sn yeterli, işlemciyi yarıya indirir
            else animating = false;
        }
        cover = ls.coverBottom(this);
        if (clipW != w || clipH != h) {
            clipW = w;
            clipH = h;
            clip.rewind();
            clip.addRoundRect(new RectF(0, 0, w, h), 14f * d, 14f * d, Path.Direction.CW);
        }
        c.save();
        c.clipPath(clip);
        c.drawColor(style.land);
        if (data == null) {
            drawNoData(c, w, h);
            c.restore();
            return;
        }
        int z = Math.max((int) MIN_Z, Math.min((int) MAX_Z, Math.round(zoom)));
        double scale = Math.pow(2, zoom - z);
        float ts = (float) (MapRender.TS * d * scale);
        double n = 1 << z;
        double left = cx * n * MapRender.TS * d * scale - w / 2f;      // dünya pikselinde sol kenar
        double top = cy * n * MapRender.TS * d * scale - anchorY();
        int tx0 = (int) Math.floor(left / ts), tx1 = (int) Math.floor((left + w) / ts);
        int ty0 = (int) Math.floor(top / ts), ty1 = (int) Math.floor((top + h) / ts);
        HashSet<Long> now = new HashSet<>();
        java.util.ArrayList<long[]> miss = new java.util.ArrayList<>();
        for (int ty = ty0; ty <= ty1; ty++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                if (tx < 0 || ty < 0 || tx >= n || ty >= n) continue;
                float x = (float) (tx * ts - left), y = (float) (ty * ts - top);
                dst.set(x, y, x + ts, y + ts);
                long k = MapData.key(z, tx, ty);
                Bitmap b = tiles.get(k);
                if (b != null) {
                    c.drawBitmap(b, null, dst, bmp);
                    continue;
                }
                now.add(k);
                miss.add(new long[]{z, tx, ty});
                // hazır değilse bir üst ya da alt düzeyden geçici olarak göster
                Bitmap pb = tiles.get(MapData.key(z - 1, tx >> 1, ty >> 1));
                if (pb != null) {
                    int hw = pb.getWidth() / 2, hx = (tx & 1) * hw, hy = (ty & 1) * hw;
                    src.set(hx, hy, hx + hw, hy + hw);
                    c.drawBitmap(pb, src, dst, bmp);
                } else {
                    for (int q = 0; q < 4; q++) {
                        Bitmap cb = tiles.get(MapData.key(z + 1, tx * 2 + (q & 1), ty * 2 + (q >> 1)));
                        if (cb == null) continue;
                        float hx = x + (q & 1) * ts / 2, hy = y + (q >> 1) * ts / 2;
                        c.drawBitmap(cb, null, new RectF(hx, hy, hx + ts / 2, hy + ts / 2), bmp);
                    }
                }
            }
        }
        wanted = now;
        for (long[] m : miss) request((int) m[0], (int) m[1], (int) m[2]);
        drawPins(c);
        drawMe(c);
        c.save();
        c.scale(d, d);                       // düğmeler ve baloncuk tasarım birimiyle çizilir
        drawButtons(c, w / d, h / d);
        drawBubble(c, w / d);
        c.restore();
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(10f * d);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(style == MapRender.DAY ? 0x99000000 : 0x99FFFFFF);
        c.drawText("© OpenStreetMap", w - 8 * d, h - cover - 6 * d, p);
        c.restore();
    }

    private void request(final int z, final int tx, final int ty) {
        final long k = MapData.key(z, tx, ty);
        if (pending.contains(k)) return;
        pending.add(k);
        final MapRender.Style s = style;
        final MapData md = data;
        bg.post(new Runnable() {
            @Override
            public void run() {
                boolean need = wanted.contains(k);
                Bitmap reuse;
                synchronized (pool) {
                    reuse = pool.poll();
                }
                final Bitmap b = need ? render.render(md, s, z, tx, ty, d, reuse) : null;
                if (reuse != null && b != reuse) synchronized (pool) {
                    pool.add(reuse);
                }
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        pending.remove(k);
                        if (b != null && s == style) tiles.put(k, b);
                        invalidate();
                    }
                });
            }
        });
    }

    private void drawNoData(Canvas c, int w, int h) {
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(0xFF6B655C);
        p.setTextSize(16f * d);
        float cy0 = (h - cover) / 2f;
        c.drawText("Harita verisi yok", w / 2f, cy0 - 10 * d, p);
        p.setTextSize(12f * d);
        c.drawText("harita.bin → /sdcard/Android/data/tr.rx300.launcher/files/", w / 2f, cy0 + 12 * d, p);
        c.save();
        c.scale(d, d);
        drawButtons(c, w / d, h / d);
        c.restore();
    }

    private void drawPins(Canvas c) {
        int w = getWidth(), h = getHeight() - cover;
        if (zoom >= 13.5f) {
            float rad = (zoom >= 15.5f ? 10f : 8f) * d;
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(rad * 1.3f);
            double ws = worldPx(), cxp = getWidth() / 2f - cx * ws, cyp = anchorY() - cy * ws;
            for (int i = 0; i < pinRows.length; i++) {
                float x = (float) (cxp + pinX[i] * ws), y = (float) (cyp + pinY[i] * ws);
                if (x < -20 * d || y < -20 * d || x > w + 20 * d || y > h + 20 * d) continue;
                int t = (Integer) pinRows[i][0];
                p.setColor(0xFFFFFFFF);
                c.drawCircle(x, y, rad + 1.5f * d, p);
                p.setColor(ParkActivity.typeColor(t));
                c.drawCircle(x, y, rad, p);
                p.setColor(0xFFFFFFFF);
                c.drawText("P", x, y + rad * 0.45f, p);
            }
        }
        if (!Double.isNaN(destLat)) {
            float x0 = sx(MapData.mx(destLon)), y0 = sy(MapData.my(destLat)), x = 0, y = 0;
            c.save();
            c.translate(x0, y0);
            c.scale(d, d);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(x, y - 16, 10.5f, p);
            p.setColor(0xFFE53935);
            c.drawCircle(x, y - 16, 9f, p);
            Path t = new Path();
            t.moveTo(x - 6, y - 10);
            t.lineTo(x + 6, y - 10);
            t.lineTo(x, y);
            t.close();
            c.drawPath(t, p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(x, y - 16, 3.5f, p);
            c.restore();
        }
    }

    private void drawMe(Canvas c) {
        if (loc == null) return;
        float x = sx(MapData.mx(loc.getLongitude())), y = sy(MapData.my(loc.getLatitude()));
        if (loc.hasAccuracy()) {
            double mpp = 40075016.686 * Math.cos(Math.toRadians(loc.getLatitude())) / worldPx();
            float ar = (float) (loc.getAccuracy() / mpp);
            if (ar > 14 * d && ar < 300 * d) {
                p.setColor(0x223B82F6);
                c.drawCircle(x, y, ar, p);
            }
        }
        c.save();
        c.translate(x, y);
        c.rotate(heading);
        c.scale(d, d);
        arrow.rewind();
        arrow.moveTo(0, -17);
        arrow.lineTo(12, 13);
        arrow.lineTo(0, 6);
        arrow.lineTo(-12, 13);
        arrow.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x55000000);
        c.translate(0, 2);
        c.drawPath(arrow, p);
        c.translate(0, -2);
        p.setColor(0xFF2F7CF6);
        c.drawPath(arrow, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.5f);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(0xFFFFFFFF);
        c.drawPath(arrow, p);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    /** Düğme arka planı; ikon rengini döndürür. */
    private int btnBg(Canvas c, RectF r) {
        boolean day = style == MapRender.DAY;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x33000000);
        c.drawRoundRect(r.left, r.top + 2, r.right, r.bottom + 2, 12, 12, p);
        p.setColor(day ? 0xF2FFFFFF : 0xF22A3038);
        c.drawRoundRect(r, 12, 12, p);
        return day ? 0xFF3A3632 : 0xFFE6E9EE;
    }

    /** Tam ekran simgesi: dört köşe. */
    private void fullIcon(Canvas c, RectF r) {
        p.setColor(btnBg(c, r));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.6f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float cx0 = r.centerX(), cy0 = r.centerY(), a = 11, b = 5;
        for (int sx0 = -1; sx0 <= 1; sx0 += 2)
            for (int sy0 = -1; sy0 <= 1; sy0 += 2) {
                float x = cx0 + sx0 * a, y = cy0 + sy0 * a;
                c.drawLine(x, y, x - sx0 * b, y, p);
                c.drawLine(x, y, x, y - sy0 * b, p);
            }
        p.setStyle(Paint.Style.FILL);
    }

    /** Konuma dön simgesi: hedef dairesi. */
    private void centerIcon(Canvas c, RectF r) {
        int col = btnBg(c, r);
        p.setColor(0xFF2F7CF6);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.6f);
        c.drawCircle(r.centerX(), r.centerY(), 10, p);
        c.drawLine(r.centerX(), r.centerY() - 16, r.centerX(), r.centerY() - 10, p);
        c.drawLine(r.centerX(), r.centerY() + 10, r.centerX(), r.centerY() + 16, p);
        c.drawLine(r.centerX() - 16, r.centerY(), r.centerX() - 10, r.centerY(), p);
        c.drawLine(r.centerX() + 10, r.centerY(), r.centerX() + 16, r.centerY(), p);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(r.centerX(), r.centerY(), 4, p);
    }

    private void roundBtn(Canvas c, RectF r, String label, float ts) {
        boolean day = style == MapRender.DAY;
        p.setColor(0x33000000);
        c.drawRoundRect(r.left, r.top + 2, r.right, r.bottom + 2, 12, 12, p);
        p.setColor(day ? 0xF2FFFFFF : 0xF22A3038);
        c.drawRoundRect(r, 12, 12, p);
        p.setColor(day ? 0xFF3A3632 : 0xFFE6E9EE);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(ts);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(label, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2, p);
    }

    private void drawButtons(Canvas c, float w, float h) {
        float vis = h - cover / d;
        float bs = 52, m = 14;
        btnFull.set(w - m - bs, m, w - m, m + bs);
        fullIcon(c, btnFull);
        float mid = vis / 2f;
        btnPlus.set(w - m - bs, mid - bs - 4, w - m, mid - 4);
        btnMinus.set(w - m - bs, mid + 4, w - m, mid + bs + 4);
        roundBtn(c, btnPlus, "+", 28);
        roundBtn(c, btnMinus, "−", 28);
        if (!follow && loc != null) {
            btnCenter.set(w - m - bs, vis - m - bs, w - m, vis - m);
            centerIcon(c, btnCenter);
        } else btnCenter.setEmpty();
    }

    private void drawBubble(Canvas c, float w) {
        bubble.setEmpty();
        if (sel == null) return;
        float x = sx(MapData.mx((Double) sel[5])) / d, y = sy(MapData.my((Double) sel[4])) / d;
        String name = (String) sel[1];
        if (name.length() > 34) name = name.substring(0, 33) + "…";
        String sub = ParkActivity.typeLabel((Integer) sel[0]);
        if (loc != null) sub += " · " + ParkActivity.km(ParkData.dist(loc.getLatitude(), loc.getLongitude(), (Double) sel[4], (Double) sel[5]));
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(16);
        float tw = Math.max(p.measureText(name), 120);
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(13);
        tw = Math.max(tw, p.measureText(sub));
        float bw = tw + 24 + 76, bh = 58;
        float l = Math.max(8, Math.min(w - bw - 8, x - bw / 2)), t = y - 18 - bh;
        if (t < 8) t = y + 18;
        bubble.set(l, t, l + bw, t + bh);
        p.setColor(0x44000000);
        c.drawRoundRect(l, t + 3, l + bw, t + bh + 3, 14, 14, p);
        p.setColor(0xFFFFFFFF);
        c.drawRoundRect(bubble, 14, 14, p);
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(0xFF1F1D1A);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(16);
        c.drawText(name, l + 14, t + 25, p);
        p.setColor(0xFF6B655C);
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(13);
        c.drawText(sub, l + 14, t + 45, p);
        RectF go = new RectF(l + bw - 70, t + 10, l + bw - 10, t + bh - 10);
        p.setColor(0xFF2F7CF6);
        c.drawRoundRect(go, 10, 10, p);
        p.setColor(0xFFFFFFFF);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(15);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText("Git", go.centerX(), go.centerY() + 5, p);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        thread.quitSafely();
    }
}
