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
import android.os.SystemClock;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.LruCache;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import java.io.File;
import java.util.HashSet;
import java.util.Locale;

/**
 * Ana ekrandaki harita uygulamanın içinde çizilir.
 * Kuzey yukarı; konumu takip eder, hıza göre yakınlaşır; park yerleri ve son hedef işaretli.
 * Veri: /sdcard/Android/data/tr.rx300.launcher/files/harita.bin (tools/mapgen.py).
 */
final class MapView extends View {
    interface Listener {
        void onNavigate(double lat, double lon, String name);

        int coverBottom(View v);

        /** Haritanın sağında üstüne binen kartların genişliği (px); 0 = yok. Her çizimde sorulur. */
        int coverRight(View v);

        void positionMapMode(float left, float centerY);

        void onStopNav();
    }

    static final float MIN_Z = 11f, MAX_Z = 18f;
    private static final float SPEED_LEFT = 16, SPEED_MAX_WIDTH = 200, SPEED_HEIGHT = 96;
    private static final float BOTTOM_MARGIN = 16, HUD_GAP = 12;

    private final Listener ls;
    private MapData data;
    private final MapRender render = new MapRender();
    private boolean nightMode = Theme.DARK_MAP;
    private MapRender.Style style = nightMode ? MapRender.NIGHT : MapRender.DAY;
    /** Çizilmiş karoların disk önbelleği (harita açılınca kurulur). */
    private volatile TileDisk disk;
    private volatile String noDataWhy = "harita.bin → /sdcard/Android/data/tr.rx300.launcher/files/";
    private final LruCache<Long, Bitmap> tiles = new LruCache<>(128);   // görünür karoları (dönme ve kesirli zum dahil) sığdırır; gerisi disk önbelleğinden gelir
    private final HashSet<Long> pending = new HashSet<>();
    private volatile java.util.Set<Long> wanted = java.util.Collections.emptySet();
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

    // navigasyon
    private RoutePlan route;
    private double[] rX = new double[0], rY = new double[0];
    private NavSession ns;
    private float rot, rot0, rot1;            // yön-yukarı dönüşü (derece)
    private final Path routePath = new Path(), tmpPath = new Path(), headPath = new Path();
    private final RectF btnStop = new RectF();
    private final CanvasButtons mapButtons = new CanvasButtons(this, 1) {
        @Override String label(int id) { return "Rotayı durdur"; }

        @Override Rect bounds(int id) {
            if (route == null) return new Rect();
            return new Rect((int) (btnStop.left * d), (int) (btnStop.top * d),
                    (int) (btnStop.right * d), (int) (btnStop.bottom * d));
        }

        @Override void click(int id) { ls.onStopNav(); }
    };

    @Override public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return mapButtons;
    }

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
    {
        UfukFont.tnum(p);
    }
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF(), half = new RectF();
    private final Path arrow = new Path();
    private final RectF btnPlus = new RectF(), btnMinus = new RectF(), btnCenter = new RectF(), btnExitFuel = new RectF(), btnRadar = new RectF(), btnSpeed = new RectF();
    private final GestureDetector gd;
    private final ScaleGestureDetector sgd;

    /** Ekran ölçeği (1280×720 ünitede 1): bütün piksel ölçüleri bununla çarpılır. */
    private final float d;

    MapView(Context c, Listener l) {
        super(c);
        ls = l;
        d = c.getResources().getDisplayMetrics().density;
        // yuvarlak köşe: görünüm dış çizgisiyle kırpılır (GPU'da neredeyse bedava; her karede clipPath pahalıydı)
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 14f * d);
            }
        });
        setClipToOutline(true);
        thread.start();
        bg = new Handler(thread.getLooper());
        bg.post(new Runnable() {
            @Override
            public void run() {
                long t0 = Perf.now();
                final File df = dataFile(getContext());
                final MapData d = MapData.open(df);
                Perf.mark("harita verisi", t0);
                if (d != null) {
                    try {
                        disk = new TileDisk(getContext(), df, Math.max(64, Math.round(MapRender.TS * MapView.this.d)));
                    } catch (Throwable t) {
                        RxLog.w(t);
                    }
                }
                if (d == null) {
                    noDataWhy = df.isFile() ? "açılamadı: " + MapData.lastError + " · " + df.getPath() : DataFiles.why(getContext(), "harita.bin");
                    android.util.Log.e("RX", "harita: " + noDataWhy);
                } else android.util.Log.i("RX", "harita açıldı: " + df + " " + d.tileCount() + " karo");
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        data = d;
                        tiles.evictAll();
                        invalidate();
                    }
                });
                if (fuel) return;
                // park yerleri: ortak arka plan havuzunda (karo çizen iş parçacığını bekletmesin; harita hemen gelir)
                Bg.run(new Runnable() {
                    @Override
                    public void run() {
                        long t1 = Perf.now();
                        Object[][] all0 = new Object[0][];
                        try {
                            ParkActivity.ensureData(getContext());
                            all0 = ParkData.all();
                        } catch (Throwable t) {
                            android.util.Log.e("RX", "park verisi", t);
                        }
                        final Object[][] all = all0;
                        final double[] px = new double[all.length], py = new double[all.length];
                        for (int i = 0; i < all.length; i++) {
                            try {
                                px[i] = MapData.mx((Double) all[i][5]);
                                py[i] = MapData.my((Double) all[i][4]);
                            } catch (Throwable ignored) {
                                RxLog.w(ignored);
                            }
                        }
                        Perf.mark("park verisi", t1);
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                if (fuel) return;          // benzin haritası: kendi iğneleri var
                                pinRows = all;
                                pinX = px;
                                pinY = py;
                                invalidate();
                            }
                        });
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
                if (rot != 0) {
                    rot = rot0 = rot1 = 0;           // elle kaydırınca harita kuzey-yukarı
                }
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
        File f = DataFiles.findCached(c, "harita.bin", "harita.bin", "harita_munih_v1.bin");
        return f != null ? f : new File(c.getExternalFilesDir(null), "harita.bin");
    }

    // ---------------- dışarıdan

    void setLocation(android.location.Location l) {
        if (l == null || holdTunnelPosition(l)) return;
        boolean first = loc == null;
        loc = l;
        if (l.hasBearing() && l.hasSpeed() && l.getSpeed() > 0.8f) {
            heading = l.getBearing();
        } else if (l.hasSpeed() && l.getSpeed() > 0.8f) {
            double dh = Drive.get(getContext()).heading;
            if (dh >= 0) heading = (float) dh;
        }
        long now = System.currentTimeMillis();
        if (now - sunCheck > 60000) {
            sunCheck = now;
            MapRender.Style s = nightMode ? MapRender.NIGHT : MapRender.DAY;
            if (!ufuk && !ufukFlat && s != style) {
                style = s;
                tiles.evictAll();
            }
        }
        rot1 = headingUp() ? heading : 0;
        if (follow) {
            float tz = zoom;
            if (now > manualZoomUntil) tz = MapData.autoZoom(l.hasSpeed() ? l.getSpeed() * 3.6f : 0, junctionDist());
            if (first) {
                cx = MapData.mx(l.getLongitude());
                cy = MapData.my(l.getLatitude());
                zoom = tz;
                rot = rot0 = rot1;
                invalidate();
            } else {
                double nx = MapData.mx(meLon()), ny = MapData.my(meLat());
                double moved = Math.hypot(nx - cx, ny - cy) * worldPx();
                if (moved < 1.5 && Math.abs(tz - zoom) < 0.01 && Math.abs(RoutePlan.norm(rot1 - rot)) < 1) invalidate();   // durunca boşuna çizim yapma
                else animateTo(nx, ny, tz);
            }
        } else invalidate();
    }

    /** Rota çiz (null: kapat). Navigasyonda harita yön-yukarı ve konum ekranın altına yakın. */
    void setRoute(RoutePlan p) {
        route = p;
        setContentDescription(p == null ? "Harita" : "Harita · Rota açık");
        ns = null;
        sel = null;
        if (p != null) {
            rX = new double[p.lat.length];
            rY = new double[p.lat.length];
            for (int i = 0; i < rX.length; i++) {
                rX[i] = MapData.mx(p.lon[i]);
                rY[i] = MapData.my(p.lat[i]);
            }
            follow = true;
            manualZoomUntil = 0;
            if (p.lat.length >= 2 && (loc == null || !loc.hasSpeed() || loc.getSpeed() <= 0.8f)) {
                int k = 1;
                while (k + 1 < p.lat.length && AudioTour.distanceM(p.lat[0], p.lon[0], p.lat[k], p.lon[k]) < 25.0) k++;
                heading = (float) AudioTour.bearingDeg(p.lat[0], p.lon[0], p.lat[k], p.lon[k]);
                rot = rot0 = rot1 = heading;
            } else if (headingUp()) {
                rot1 = heading;
            }
            setDest(p.destLat, p.destLon, p.destName);
        } else {
            rot = rot0 = rot1 = 0;
            destLat = Double.NaN;
        }
        invalidate();
    }

    /** Benzin sayfası: park işaretleri yerine istasyonlar (FuelData satırları). */
    private volatile boolean fuel;

    private Runnable exitFuelMap;

    void setFuelPins(Object[][] rows, Runnable onExit) {
        exitFuelMap = onExit;
        fuel = true;
        double[] x = new double[rows.length], y = new double[rows.length];
        for (int i = 0; i < rows.length; i++) {
            x[i] = MapData.mx((Double) rows[i][5]);
            y[i] = MapData.my((Double) rows[i][4]);
        }
        pinRows = rows;
        pinX = x;
        pinY = y;
        sel = null;
        invalidate();
    }

    /** Haritayı bir noktaya ortala (takibi bırakır). */
    void showPoint(double lat, double lon, float z) {
        follow = false;
        animating = false;
        cx = MapData.mx(lon);
        cy = MapData.my(lat);
        zoom = Math.max(MIN_Z, Math.min(MAX_Z, z));
        invalidate();
    }

    private String rowName(Object[] r) {
        return fuel ? FuelData.title(r) : (String) r[1];
    }

    private double junctionDist() {
        return ns != null && !ns.arrived && ns.nextMan() != null ? ns.distToNext() : -1;
    }

    void setNightMode(boolean night) {
        if (ufuk || ufukFlat) return;
        if (nightMode == night && style == (night ? MapRender.NIGHT : MapRender.DAY)) return;
        nightMode = night;
        style = night ? MapRender.NIGHT : MapRender.DAY;
        tiles.evictAll();
        invalidate();
    }

    boolean isNightMode() {
        return nightMode;
    }

    void setSession(NavSession s) {
        ns = s;
        invalidate();
    }

    boolean holdTunnelPosition(android.location.Location location) {
        return false;
    }

    private boolean headingUp() {
        return follow;
    }

    void setDest(double lat, double lon, String name) {
        destLat = lat;
        destLon = lon;
        destName = name;
        invalidate();
    }

    void release() {
        tiles.evictAll();
    }

    // ---------------- hareket

    private final java.text.SimpleDateFormat etaFmt = new java.text.SimpleDateFormat("HH:mm", Locale.GERMANY);
    private final java.util.Date etaDate = new java.util.Date();
    private float wsZoom = Float.NaN;
    private double wsVal;

    /** Dünya genişliği (piksel); yakınlık değişmedikçe yeniden hesaplanmaz (her iğne/nokta için Math.pow yok). */
    private double worldPx() {
        if (zoom != wsZoom) {
            wsZoom = zoom;
            wsVal = MapRender.TS * d * Math.pow(2, zoom);
        }
        return wsVal;
    }

    /** Konum işaretinin ekrandaki yeri: görünen alanın (klima panelinin üstü) ortası. */
    /** Sağdaki yüzen kartların kapattığı genişlik (px); harita merkezi açık kalan alanın ortası olur. */
    private int coverR;

    private float cxs() {
        return (getWidth() - coverR) / 2f;
    }

    // ---------------------------------------------------------------- Ufuk: perspektifli zemin
    private boolean ufuk;
    private int ufukHz;
    private int ufukVer = -1;
    private Ufuk.Pal upal;
    private final android.graphics.Matrix persp = new android.graphics.Matrix();
    private final float[] qsrc = new float[8], qdst = new float[8];
    private float qa, qb, qTop, qBot, qTopH, qBotH, qcos = 1, qsin;
    private android.graphics.LinearGradient fogShader;
    private int fogKey;
    private final Paint fogP = new Paint();

    /** Ufuk tasarımı: harita ufkun (hzPx) altına yatırılır; renkler paletten. */
    void setUfuk(boolean on, int hzPx) {
        ufuk = on;
        ufukHz = hzPx;
        ufukVer = -1;
        if (on) follow = true;
        invalidate();
    }

    boolean isUfuk() {
        return ufuk;
    }

    void zoomStep(float dz) {
        zoomAt(dz, cxs(), anchorY());
        manualZoomUntil = System.currentTimeMillis() + 20000;
    }

    void recenter() {
        follow = true;
        manualZoomUntil = 0;
        if (loc != null) animateTo(MapData.mx(loc.getLongitude()), MapData.my(loc.getLatitude()),
                MapData.autoZoom(loc.hasSpeed() ? loc.getSpeed() * 3.6f : 0, junctionDist()));
        invalidate();
    }

    private boolean ufukFlat;

    /** Düz harita (benzin, park) Ufuk paletinin renkleriyle; perspektif yok. */
    void setUfukFlat(boolean on) {
        ufukFlat = on;
        ufukVer = -1;
        invalidate();
    }

    private void ufukStyle() {
        Ufuk.Pal pl = Ufuk.pal(getContext());
        if (pl != upal || ufukVer != Ufuk.version) {
            boolean changed = pl != upal;
            upal = pl;
            ufukVer = Ufuk.version;
            if (changed || style == MapRender.DAY || style == MapRender.NIGHT) {
                style = Ufuk.mapStyle(pl);
                if (ufuk) style.drawLabels = false;
                tiles.evictAll();
            }
        }
    }

    private void ufukPrepare(int w, int h) {
        ufukStyle();
        cover = 0;
        coverR = 0;
        qa = cxs();
        qb = anchorY();
        // hıza göre bakış: yavaşken daha tepeden (yakın ve net), hızlanınca kamera yatar, ufuk açılır
        float target = (float) Math.min(1, Math.max(0, Drive.get(getContext()).kmh) / 110.0);
        tilt = tilt < 0 ? target : tilt + (target - tilt) * 0.06f;
        if (Math.abs(target - tilt) > 0.01f) postInvalidateDelayed(33);
        qTop = qb - (0.45f + 0.17f * tilt) * w;
        qBot = qb + 0.12f * w;
        qTopH = (0.76f + 0.14f * tilt) * w;
        qBotH = 0.26f * w;
        qsrc[0] = qa - qTopH; qsrc[1] = qTop;
        qsrc[2] = qa + qTopH; qsrc[3] = qTop;
        qsrc[4] = qa + qBotH; qsrc[5] = qBot;
        qsrc[6] = qa - qBotH; qsrc[7] = qBot;
        qdst[0] = 0; qdst[1] = ufukHz;
        qdst[2] = w; qdst[3] = ufukHz;
        qdst[4] = w; qdst[5] = h;
        qdst[6] = 0; qdst[7] = h;
        persp.setPolyToPoly(qsrc, 0, qdst, 0, 4);
    }

    private float tilt = -1;

    /**
     * Ufuk çizgisinde bir noktanın ekran x'i (yön-yukarı haritada, araçtan o noktaya bakış açısıyla).
     * Görüş alanı dışındaysa kenara yapışır; out[0] = -1 sol, +1 sağ, 0 içeride.
     */
    float horizonX(double lat, double lon, int[] out) {
        int w = getWidth();
        if (w == 0 || loc == null || qb <= qTop) {
            if (out != null) out[0] = 0;
            return Float.NaN;
        }
        double la0 = meLat(), lo0 = meLon();
        double brg = Math.toDegrees(Math.atan2((lon - lo0) * Math.cos(Math.toRadians(la0)), lat - la0));
        double rel = RoutePlan.norm(brg - rot);
        double tanTop = qTopH / (qb - qTop);
        double x = w / 2.0 + Math.tan(Math.toRadians(Math.max(-89, Math.min(89, rel)))) / tanTop * (w / 2.0);
        int side = Math.abs(rel) > 80 || x < 0 || x > w ? (rel < 0 ? -1 : 1) : 0;
        if (out != null) out[0] = side;
        if (side != 0) return side < 0 ? 0 : w;
        return (float) x;
    }

    /** Döndürülmüş haritada yamuğu kapsayan yarıçap. */
    private float ufukReach() {
        return (float) Math.max(Math.hypot(qTopH, qb - qTop), Math.hypot(qBotH, qBot - qb));
    }

    /** Karonun merkezi (döndürme sonrası) yamuğun içinde mi (karo yarıçapı kadar pay ile). */
    private boolean inQ(float x, float y, float x2, float y2) {
        float mx = (x + x2) / 2 - qa, my = (y + y2) / 2 - qb;
        float fx = qa + mx * qcos - my * qsin, fy = qb + mx * qsin + my * qcos;
        float r = (x2 - x) * 0.75f;
        if (fy < qTop - r || fy > qBot + r) return false;
        float t = Math.max(0, Math.min(1, (fy - qTop) / (qBot - qTop)));
        float half = qTopH + (qBotH - qTopH) * t;
        return Math.abs(fx - qa) <= half + r;
    }

    /** Çizgi noktaları (NaN: yeni parça). */
    private static final class Poly {
        float[] a = new float[2048];
        int n;

        void reset() {
            n = 0;
        }

        private void put(float x, float y) {
            if (n + 2 > a.length) a = java.util.Arrays.copyOf(a, a.length * 2);
            a[n++] = x;
            a[n++] = y;
        }

        void move(float x, float y) {
            put(Float.NaN, Float.NaN);
            put(x, y);
        }

        void line(float x, float y) {
            put(x, y);
        }
    }

    private final Poly routePts = new Poly(), pastPts = new Poly();
    private final android.graphics.Matrix rotM = new android.graphics.Matrix();
    private final float[] cp = new float[4];

    /**
     * Çizgiyi ekrana taşır, kameranın arkasında kalan kısmı atarak: perspektif dönüşümü kamera düzleminin
     * gerisindeki noktaları ufkun üstüne aynalar (geçilen rota ileride "hayalet çizgi" gibi görünüyordu).
     */
    private void clipToView(Poly src, Path out) {
        out.rewind();
        float lim = qBot + 0.02f * getWidth();         // ekranın alt kenarı qBot'a denk; biraz aşağısına kadar
        boolean pen = false, have = false;
        float px = 0, py = 0;
        for (int i = 0; i < src.n; i += 2) {
            if (Float.isNaN(src.a[i])) {
                have = false;
                pen = false;
                continue;
            }
            cp[0] = src.a[i];
            cp[1] = src.a[i + 1];
            rotM.mapPoints(cp, 0, cp, 0, 1);
            float x = cp[0], y = cp[1];
            boolean in = y <= lim;
            if (have) {
                boolean pin = py <= lim;
                if (pin && in) {
                    lineP(out, x, y, !pen);
                    pen = true;
                } else if (pin != in) {
                    float t = (lim - py) / (y - py), ix = px + (x - px) * t;
                    if (pin) {
                        lineP(out, ix, lim, !pen);
                        pen = false;
                    } else {
                        lineP(out, ix, lim, true);
                        lineP(out, x, y, false);
                        pen = true;
                    }
                }
            } else if (in) {
                lineP(out, x, y, true);
                pen = true;
            }
            px = x;
            py = y;
            have = true;
        }
    }

    private void lineP(Path out, float x, float y, boolean move) {
        cp[2] = x;
        cp[3] = y;
        persp.mapPoints(cp, 2, cp, 2, 1);
        if (move) out.moveTo(cp[2], cp[3]);
        else out.lineTo(cp[2], cp[3]);
    }

    private boolean ufukRoute;
    private final Path pastPath = new Path(), chev = new Path(), ufukChev = new Path(), cone = new Path();
    private final Path ufukPath = new Path();
    private final android.graphics.Matrix ufukM = new android.graphics.Matrix();
    private final float[] ufukPt = new float[2];

    /**
     * Rota ve araç işareti perspektifli tuvale değil, ekrana çizilir: noktalar aynı dönüş + perspektif
     * matrisiyle taşınır (bazı sürücülerde perspektifli tuvalde kalın çizgi görünmüyordu).
     */
    private void ufukOverlay(Canvas c, float ay) {
        ufukM.set(persp);
        if (rot != 0) ufukM.preRotate(-rot, cxs(), ay);
        rotM.setRotate(-rot, cxs(), ay);
        c.save();
        c.clipRect(0, ufukHz, getWidth(), getHeight());
        if (ufukRoute && upal != null && !pastPath.isEmpty()) {
            clipToView(pastPts, ufukPath);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(Ufuk.alpha(upal.route, 0x48));
            p.setStrokeWidth(6 * d);
            c.drawPath(ufukPath, p);
            p.setStyle(Paint.Style.FILL);
        }
        if (upal != null) ufukPins(c);
        if (ufukRoute && upal != null) {
            clipToView(routePts, ufukPath);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(Ufuk.alpha(upal.route, 0x50));
            p.setStrokeWidth(24 * d);
            c.drawPath(ufukPath, p);
            p.setColor(upal.route);
            p.setStrokeWidth(10 * d);
            c.drawPath(ufukPath, p);
            p.setColor(upal.routeHi);
            p.setStrokeWidth(4 * d);
            c.drawPath(ufukPath, p);
            p.setStyle(Paint.Style.FILL);
            routeChevrons(c);
        }
        beaconShown = false;
        if (ufukRoute && upal != null) ufukTurnArrows(c);
        if (loc != null && upal != null) {
            // takipte ok kameranın merkezinde: kamera sabit hızla kaydığı için ok da akıcı ilerler
            if (follow) {
                ufukPt[0] = cxs();
                ufukPt[1] = ay;
            } else {
                ufukPt[0] = sx(MapData.mx(meLon()));
                ufukPt[1] = sy(MapData.my(meLat()));
            }
            ufukM.mapPoints(ufukPt);
            ufukLabels(c, ufukPt[0], ufukPt[1]);
            if (upal.dark) headlights(c, ufukPt[0], ufukPt[1], heading - rot);
            streetLabel(c, ufukPt[0], ufukPt[1] + 40 * d);
            c.save();
            c.translate(ufukPt[0], ufukPt[1]);
            // Konum taban halkasi (Konsept A 3D puck): yumuşak gölge + hafifçe nefes alan halka
            p.setStyle(Paint.Style.FILL);
            p.setColor(upal.dark ? 0x40000000 : 0x26000000);
            c.drawOval(-20 * d, -6 * d, 20 * d, 12 * d, p);
            float br = 0.5f + 0.5f * (float) Math.sin(SystemClock.uptimeMillis() / 700.0);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * d);
            p.setColor(Ufuk.alpha(upal.acc, (upal.dark ? 0x50 : 0x40) + Math.round(br * 0x30)));
            float rr = 24 * d + br * 2 * d;
            c.drawOval(-rr, -10 * d - br * d, rr, 14 * d + br * d, p);   // yalnız zaten çizilen karelerde nefes alır (ek kare yok)
            c.rotate(heading - rot);
            c.scale(1.85f * d, 1.85f * d);
            // Zemin golgesi
            arrow.rewind();
            arrow.moveTo(0, -17);
            arrow.lineTo(12, 13);
            arrow.lineTo(0, 6);
            arrow.lineTo(-12, 13);
            arrow.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x55000000);
            c.translate(0, 3);
            c.drawPath(arrow, p);
            c.translate(0, -3);
            // Sol kanat (parlak metalik gumus)
            arrow.rewind();
            arrow.moveTo(0, -17);
            arrow.lineTo(0, 6);
            arrow.lineTo(-12, 13);
            arrow.close();
            p.setColor(upal.dark ? 0xFFF8FAFC : 0xFF1E293B);
            c.drawPath(arrow, p);
            // Sag kanat (hafif golgeli 3D derinlik)
            arrow.rewind();
            arrow.moveTo(0, -17);
            arrow.lineTo(12, 13);
            arrow.lineTo(0, 6);
            arrow.close();
            p.setColor(upal.dark ? 0xFFC2D0E0 : 0xFF475569);
            c.drawPath(arrow, p);
            // Ince dis kenar
            arrow.rewind();
            arrow.moveTo(0, -17);
            arrow.lineTo(12, 13);
            arrow.lineTo(0, 6);
            arrow.lineTo(-12, 13);
            arrow.close();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(upal.dark ? 0xCC020408 : 0xE6FFFFFF);
            c.drawPath(arrow, p);
            // üst kenar parlaması: sırt çizgisi (cam/metal hissi)
            p.setStrokeWidth(0.9f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(upal.dark ? 0xCCFFFFFF : 0x99FFFFFF);
            c.drawLine(0, -15.5f, 0, 4.5f, p);
            p.setColor(upal.dark ? 0x66FFFFFF : 0x55FFFFFF);
            c.drawLine(-1.2f, -13.5f, -9.8f, 11.2f, p);
            p.setStyle(Paint.Style.FILL);
            c.restore();
        }
        c.restore();
    }

    // ------------------------------------------------------------ ufuk: yola çizilen dönüş okları
    private void ufukTurnArrows(Canvas c) {
        if (ns == null || ns.arrived || route == null || route.lat == null || route.cum == null) return;
        RoutePlan.Man m = ns.nextMan();
        double dist = ns.distToNext();
        if (m == null || dist > 600 || dist < 0) return;
        // Yaklasan donus kavsaginda parlayan donus halkasi (turn beacon) + dik cadde etiketi
        double[] tp = HorizonBend.at(route.lat, route.lon, route.cum, m.at);
        pinPt[0] = sx(MapData.mx(tp[1]));
        pinPt[1] = sy(MapData.my(tp[0]));
        ufukM.mapPoints(pinPt);
        if (pinPt[1] > ufukHz + 10 && pinPt[1] < getHeight() - 20 && pinPt[0] > 20 && pinPt[0] < getWidth() - 20) {
            float bx = pinPt[0], by = pinPt[1];
            float pulse = 0.85f + 0.15f * (float) Math.sin(System.currentTimeMillis() / 240.0);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ufuk.alpha(upal.route, 0x38));
            c.drawOval(bx - 26 * d * pulse, by - 11 * d * pulse, bx + 26 * d * pulse, by + 11 * d * pulse, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.2f * d);
            p.setColor(Ufuk.alpha(upal.routeHi, 0xE0));
            c.drawOval(bx - 16 * d * pulse, by - 6.5f * d * pulse, bx + 16 * d * pulse, by + 6.5f * d * pulse, p);
            p.setStyle(Paint.Style.FILL);
            if (m.road != null && !m.road.isEmpty()) {
                if (!m.road.equals(beaconRoad)) {            // kısaltılmış adı bir kez üret (her karede yeni metin yok)
                    beaconRoad = m.road;
                    beaconText = m.road.length() > 24 ? m.road.substring(0, 23) + "…" : m.road;
                }
                String rn = beaconText;
                p.setTypeface(lblTf);
                p.setTextSize(13 * d);
                p.setTextAlign(Paint.Align.CENTER);
                float tw = p.measureText(rn);
                float padX = 10 * d, padY = 5 * d;
                lblR.set(bx - tw / 2f - padX, by - 36 * d - padY, bx + tw / 2f + padX, by - 18 * d + padY);
                p.setColor(Ufuk.alpha(upal.dark ? 0xFF060A12 : 0xFFFFFFFF, 0xD8));
                c.drawRoundRect(lblR, 8 * d, 8 * d, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1 * d);
                p.setColor(Ufuk.alpha(upal.route, 0x88));
                c.drawRoundRect(lblR, 8 * d, 8 * d, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(upal.txt);
                c.drawText(rn, bx, by - 22 * d, p);
                beaconRect.set(lblR);
                beaconShown = true;
            }
            if (moving()) postInvalidateDelayed(40);     // durunca (kırmızı ışık) nabız için sürekli kare çizme
        }
        if (dist > 250) return;
        double lat0 = meLat();
        float ppm = (float) (worldPx() / (40075016.686 * Math.cos(Math.toRadians(lat0))));   // metre başına piksel
        float L = 5 * ppm, W = 6.5f * ppm;
        long t = System.currentTimeMillis();
        int n = 0;
        for (int i = 0; i < 6; i++) {
            double s = m.at - 36 + i * 12;
            if (s < ns.progress + 4) continue;
            double[] a = HorizonBend.at(route.lat, route.lon, route.cum, s), b = HorizonBend.at(route.lat, route.lon, route.cum, s + 3);
            float x0 = sx(MapData.mx(a[1])), y0 = sy(MapData.my(a[0])), x1 = sx(MapData.mx(b[1])), y1 = sy(MapData.my(b[0]));
            float dx = x1 - x0, dy = y1 - y0, len = (float) Math.hypot(dx, dy);
            if (len < 0.01f) continue;
            dx /= len;
            dy /= len;
            float px = -dy, py = dx;
            chev.rewind();
            chev.moveTo(x0 + dx * L * 0.5f, y0 + dy * L * 0.5f);
            chev.lineTo(x0 - dx * L * 0.5f + px * W * 0.5f, y0 - dy * L * 0.5f + py * W * 0.5f);
            chev.lineTo(x0 - dx * L * 0.15f, y0 - dy * L * 0.15f);
            chev.lineTo(x0 - dx * L * 0.5f - px * W * 0.5f, y0 - dy * L * 0.5f - py * W * 0.5f);
            chev.close();
            chev.transform(ufukM, ufukChev);
            // dönüşe doğru akan ışık dalgası
            float wave = (float) Math.max(0, Math.cos(t / 260.0 - i * 0.9));
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ufuk.alpha(0xFFFFFFFF, (int) (110 + 145 * wave)));
            c.drawPath(ufukChev, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * d);
            p.setColor(upal.route);
            c.drawPath(ufukChev, p);
            p.setStyle(Paint.Style.FILL);
            n++;
        }
        if (n > 0 && moving()) postInvalidateDelayed(40);
    }

    /** Araç hareket ediyor mu (dururken süs animasyonları için ek kare çizilmesin: işlemci, pil). */
    private boolean moving() {
        return loc != null && loc.hasSpeed() && loc.getSpeed() > 1f;
    }

    // ------------------------------------------------------------ ufuk: zeminde dik duran işaretler
    private final float[] pinPt = new float[2];

    private void ufukPins(Canvas c) {
        int h = getHeight();
        float span = Math.max(1, h - ufukHz);
        if (route == null && zoom >= 13.5f && pinRows != null) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UfukFont.semi());
            for (int i = 0; i < pinRows.length; i++) {
                pinPt[0] = sx(pinX[i]);
                pinPt[1] = sy(pinY[i]);
                ufukM.mapPoints(pinPt);
                float x = pinPt[0], y = pinPt[1];
                if (y < ufukHz + 6 || y > h + 30 || x < -30 || x > getWidth() + 30) continue;
                float k = (y - ufukHz) / span, sc = 0.45f + 0.8f * k;
                int al = (int) (255 * Math.min(1, k / 0.22f));                 // ufukta sisin içinden belirir
                float r = 9 * sc * d, stem = 16 * sc * d;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1, 1.6f * sc * d));
                p.setColor(Ufuk.alpha(upal.dim, al));
                c.drawLine(x, y, x, y - stem, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ufuk.alpha(0x33000000, al / 2));
                c.drawOval(x - r * 0.8f, y - r * 0.25f, x + r * 0.8f, y + r * 0.25f, p);
                p.setColor(Ufuk.alpha(ParkActivity.typeColor((Integer) pinRows[i][0]), al));
                c.drawCircle(x, y - stem - r, r, p);
                p.setColor(Ufuk.alpha(0xFFFFFFFF, al));
                p.setTextSize(r * 1.3f);
                c.drawText("P", x, y - stem - r + r * 0.45f, p);
            }
        }
        if (!Double.isNaN(destLat)) {
            pinPt[0] = sx(MapData.mx(destLon));
            pinPt[1] = sy(MapData.my(destLat));
            ufukM.mapPoints(pinPt);
            float x = pinPt[0], y = pinPt[1];
            if (y >= ufukHz + 4 && y <= h + 40) {
                float k = (y - ufukHz) / span, sc = 0.6f + 0.9f * k;
                int al = (int) (255 * Math.min(1, k / 0.15f));
                float r = 11 * sc * d, stem = 30 * sc * d;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2 * sc * d);
                p.setColor(Ufuk.alpha(0xFFE53935, al));
                c.drawLine(x, y, x, y - stem, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ufuk.alpha(0x40000000, al / 2));
                c.drawOval(x - r, y - r * 0.3f, x + r, y + r * 0.3f, p);
                p.setColor(Ufuk.alpha(0xFFE53935, al));
                c.drawCircle(x, y - stem - r, r, p);
                p.setColor(Ufuk.alpha(0xFFFFFFFF, al));
                c.drawCircle(x, y - stem - r, r * 0.38f, p);
            }
        }
    }

    // ------------------------------------------------------------ ufuk: gece far ışığı ve sokak adı
    private android.graphics.Shader coneShader;
    private int coneKey;
    private final android.graphics.Matrix coneM = new android.graphics.Matrix();

    /**
     * Far huzmesi (Konsept A 2.3): imlecin önünden ileri ~110 dp, yaklaşık ±26° yayılan yumuşak ışık.
     * Köşeli koni koyu haritada kirli duruyordu; ileri uzatılmış eliptik degrade kenarsız bir huzme verir.
     */
    private void headlights(Canvas c, float x, float y, float ang) {
        float len = 110 * d, half = (float) Math.tan(Math.toRadians(26)) * len * 0.62f;
        if (coneShader == null) coneShader = new android.graphics.RadialGradient(0, 0, 1,
                new int[]{0x38FFE8C2, 0x148FE9FF, 0x00000000}, new float[]{0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP);
        int key = Float.floatToIntBits(x) * 31 + Float.floatToIntBits(y) * 7 + Float.floatToIntBits(ang);
        if (key != coneKey) {                       // gölgelendirici bir kez; yalnız konum/yön matrisi güncellenir
            coneKey = key;
            // tuval aşağıda (x,y) çevresinde döndürülüyor: gölgelendirici o dönmüş düzlemde, yalnız ileri kaydırılır
            coneM.setScale(half, len * 0.55f);
            coneM.postTranslate(x, y - len * 0.5f);
            coneShader.setLocalMatrix(coneM);
        }
        p.setStyle(Paint.Style.FILL);
        p.setShader(coneShader);
        c.save();
        c.rotate(ang, x, y);
        c.drawRect(x - half, y - len * 1.1f, x + half, y, p);
        c.restore();
        p.setShader(null);
    }

    // ------------------------------------------------------------ ufuk: rota içi yön okları (Konsept A 2.4)
    private final android.graphics.PathMeasure routePm = new android.graphics.PathMeasure();
    private final float[] pmPos = new float[2], pmTan = new float[2];

    /** Rota boyunca her ~55 dp'de rota yönüne bakan ince, yarı saydam ">" okları; ufka doğru küçülür. */
    private void routeChevrons(Canvas c) {
        float step = 55 * d, hz = ufukHz, H = getHeight() - hz;
        if (H <= 0) return;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        routePm.setPath(ufukPath, false);
        do {
            float L = routePm.getLength();
            for (float s = step * 0.6f; s < L; s += step) {
                if (!routePm.getPosTan(s, pmPos, pmTan)) continue;
                float depth = (pmPos[1] - hz) / H;
                if (depth < 0.18f) continue;                  // ufka çok yakın: okunmaz, gürültü
                float k = Math.min(1f, 0.45f + depth * 0.7f), a = 4.2f * d * k, b = 3.6f * d * k;
                float tx = pmTan[0], ty = pmTan[1], nx = -ty, ny = tx;
                float cxp = pmPos[0] + tx * a * 0.5f, cyp = pmPos[1] + ty * a * 0.5f;
                p.setStrokeWidth(1.6f * d * k);
                p.setColor(Ufuk.alpha(0xFFFFFFFF, Math.round(0x40 + 0x50 * k)));
                c.drawLine(cxp - tx * a + nx * b, cyp - ty * a + ny * b, cxp, cyp, p);
                c.drawLine(cxp - tx * a - nx * b, cyp - ty * a - ny * b, cxp, cyp, p);
            }
        } while (routePm.nextContour());
        p.setStyle(Paint.Style.FILL);
    }

    // ------------------------------------------------------------ ufuk: dik cadde etiketleri (Konsept A Faz 2)
    private volatile UfukLabels.Set labelSet;
    private volatile boolean labelBusy;
    private long labelAt;
    private boolean beaconShown;
    private String beaconRoad, beaconText;
    private final RectF beaconRect = new RectF();
    private final float[] lblPt = new float[2];
    private final RectF[] lblUsed = {new RectF(), new RectF(), new RectF(), new RectF(), new RectF(), new RectF()};
    private final String[] lblDone = new String[4];
    private final RectF lblTmp = new RectF();

    private void refreshLabels() {
        final MapData md = data;
        if (md == null || labelBusy) return;
        UfukLabels.Set cur = labelSet;
        long now = SystemClock.uptimeMillis();
        double moved = cur == null ? Double.MAX_VALUE : Math.hypot(cx - cur.qx, cy - cur.qy) * worldPx();
        if (moved < 90 * d && now - labelAt < 5000) return;
        labelBusy = true;
        labelAt = now;
        final double qx = cx, qy = cy, r = getHeight() * 1.4 / worldPx();
        final double hr = Math.toRadians(heading), ax = qx + Math.sin(hr) * r * 0.45, ay = qy - Math.cos(hr) * r * 0.45;
        Bg.run(new Runnable() {
            @Override
            public void run() {
                try {
                    labelSet = UfukLabels.build(md, qx, qy, r, ax, ay);
                } catch (Throwable t) {
                    RxLog.w(t);
                } finally {
                    labelBusy = false;
                    postInvalidate();
                }
            }
        });
    }

    /** En fazla 4 dik, yatay ve keskin cadde adı; koyu hale ile; birbirine, imlece, dönüş etiketine çarpmaz. */
    private void ufukLabels(Canvas c, float px, float py) {
        refreshLabels();
        UfukLabels.Set ls = labelSet;
        if (ls == null || ls.n == 0) return;
        int w = getWidth(), h = getHeight();
        float hz = ufukHz, H = h - hz, bottom = h * 0.76f;
        RoadIndex.Result rd = Drive.get(getContext()).road;
        String curRoad = rd != null && rd.dist <= 40 ? rd.name : null;
        RoutePlan.Man nm = ns != null && !ns.arrived ? ns.nextMan() : null;
        String nextRoad = beaconShown && nm != null ? nm.road : null;
        int used = 0, placed = 0;
        lblUsed[used++].set(px - 70 * d, py - 60 * d, px + 70 * d, py + 70 * d);     // imleç + altındaki sokak adı
        if (beaconShown) lblUsed[used++].set(beaconRect);
        p.setTypeface(lblTf);
        p.setTextAlign(Paint.Align.CENTER);
        p.setStrokeJoin(Paint.Join.ROUND);
        for (int i = 0; i < ls.n && placed < 4; i++) {
            String s = ls.name[i];
            if (s.equals(curRoad) || s.equals(nextRoad)) continue;
            boolean dup = false;
            for (int q = 0; q < placed; q++) if (s.equals(lblDone[q])) dup = true;
            if (dup) continue;
            lblPt[0] = sx(ls.wx[i]);
            lblPt[1] = sy(ls.wy[i]);
            ufukM.mapPoints(lblPt);
            float x = lblPt[0], y = lblPt[1];
            float depth = (y - hz) / H;
            if (depth < 0.14f || y > bottom || x < 40 * d || x > w - 40 * d) continue;
            float k = Math.min(1f, 0.55f + depth * 0.6f);
            float size = (12 + 2 * k) * d;
            p.setTextSize(size);
            String t = s.length() > 24 ? s.substring(0, 23) + "…" : s;
            float tw = p.measureText(t);
            lblTmp.set(x - tw / 2 - 6 * d, y - size, x + tw / 2 + 6 * d, y + size * 0.35f);
            boolean hit = false;
            for (int q = 0; q < used; q++) if (RectF.intersects(lblUsed[q], lblTmp)) hit = true;
            if (hit) continue;
            if (used < lblUsed.length) lblUsed[used++].set(lblTmp);
            lblDone[placed++] = s;
            int al = Math.round(255 * Math.min(1f, 0.45f + depth));          // uzaktakiler hafifçe solar
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * d);
            p.setColor(Ufuk.alpha(upal.dark ? 0xFF03060B : 0xFFFFFFFF, Math.round(al * 0.86f)));
            c.drawText(t, x, y, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ufuk.alpha(upal.dark ? 0xFFDCE6F2 : 0xFF1E293B, al));
            c.drawText(t, x, y, p);
        }
    }

    private final RectF lblR = new RectF();
    private final Typeface lblTf = UfukFont.med();

    private void streetLabel(Canvas c, float x, float y) {
        RoadIndex.Result rd = Drive.get(getContext()).road;
        if (rd == null || rd.dist > 40) return;
        String s = rd.name != null && !rd.name.isEmpty() ? rd.name : rd.ref;
        if (s == null || s.isEmpty()) return;
        p.setTypeface(lblTf);
        p.setTextSize(13 * d);
        p.setTextAlign(Paint.Align.CENTER);
        float max = 260 * d;
        if (p.measureText(s) > max) {
            int n = p.breakText(s, true, max - p.measureText("…"), null);
            s = s.substring(0, Math.max(1, n)).trim() + "…";
        }
        float tw = p.measureText(s);
        lblR.set(x - tw / 2 - 10 * d, y - 13 * d, x + tw / 2 + 10 * d, y + 7 * d);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ufuk.alpha(upal.dark ? upal.ground : 0xFFFFFFFF, 0xD8));
        c.drawRoundRect(lblR, 10 * d, 10 * d, p);
        p.setColor(upal.txt);
        c.drawText(s, x, y + 1.5f * d, p);
    }

    /** Ufka doğru sis: zemin rengi uzakta haritayı örter. */
    private void ufukFog(Canvas c, int w, int h) {
        int g = style.land;
        int key = g ^ (ufukHz * 31) ^ (h * 7);
        if (fogShader == null || fogKey != key) {
            fogKey = key;
            float end = ufukHz + (h - ufukHz) * 0.42f;
            fogShader = new android.graphics.LinearGradient(0, ufukHz, 0, end, new int[]{g, Ufuk.alpha(g, 0xB0), Ufuk.alpha(g, 0)},
                    new float[]{0f, 0.35f, 1f}, android.graphics.Shader.TileMode.CLAMP);
        }
        fogP.setShader(fogShader);
        c.drawRect(0, ufukHz, w, ufukHz + (h - ufukHz) * 0.42f + 1, fogP);
        fogP.setShader(null);
        fogP.setColor(g);
        c.drawRect(0, 0, w, ufukHz, fogP);
    }

    private float anchorY() {
        return (getHeight() - cover) * (headingUp() ? 0.70f : 0.5f);
    }

    private int cover;

    private void zoomAt(float dz, float fx, float fy) {
        float nz = Math.max(MIN_Z, Math.min(MAX_Z, zoom + dz));
        double ws0 = worldPx();
        double wx = cx + (fx - cxs()) / ws0, wy = cy + (fy - anchorY()) / ws0;
        zoom = nz;
        double ws1 = worldPx();
        if (!follow) {
            cx = wx - (fx - cxs()) / ws1;
            cy = wy - (fy - anchorY()) / ws1;
        }
        animating = false;
        manualZoomUntil = System.currentTimeMillis() + 60000;
        invalidate();
    }

    /** Okun yeri: navigasyonda rotaya oturtulmuş nokta (titremesin), yoksa GPS. */
    private double meLat() {
        return ns != null && ns.offM < NavSession.OFF_ROUTE_M && ns.snapLat != 0 ? ns.snapLat : loc.getLatitude();
    }

    private double meLon() {
        return ns != null && ns.offM < NavSession.OFF_ROUTE_M && ns.snapLon != 0 ? ns.snapLon : loc.getLongitude();
    }

    private void animateTo(double x, double y, float z) {
        rot0 = rot;
        ax0 = cx; ay0 = cy; az0 = zoom;
        ax1 = x; ay1 = y; az1 = z;
        animStart = System.currentTimeMillis();
        animating = true;
        postInvalidateOnAnimation();
    }

    private void tap(float x, float y) {
        float lx = x / d, ly = y / d;          // düğme ve baloncuk dikdörtgenleri tasarım biriminde
        if (btnPlus.contains(lx, ly)) { zoomAt(1f, cxs(), anchorY()); return; }
        if (btnMinus.contains(lx, ly)) { zoomAt(-1f, cxs(), anchorY()); return; }
        if (exitFuelMap != null && btnExitFuel.contains(lx, ly)) { exitFuelMap.run(); return; }
        if (btnRadar.contains(lx, ly)) {
            Drive dr = Drive.get(getContext());
            dr.setRadar(!dr.radarOn());
            invalidate();
            return;
        }
        if (route != null && btnStop.contains(lx, ly)) { ls.onStopNav(); return; }
        if (!fuel && !btnSpeed.isEmpty() && btnSpeed.contains(lx, ly)) {
            if (getContext() instanceof MainActivity) {
                ((MainActivity) getContext()).openSpeed();
                return;
            }
        }
        if (rot != 0) {                       // harita dönükken dokunulan noktayı düz haritaya çevir
            float ay = anchorY(), ox = x - cxs(), oy = y - ay;
            double r = Math.toRadians(rot);
            x = (float) (cxs() + ox * Math.cos(r) - oy * Math.sin(r));
            y = (float) (ay + ox * Math.sin(r) + oy * Math.cos(r));
        }
        if (btnCenter.contains(lx, ly)) {
            follow = true;
            manualZoomUntil = 0;
            if (loc != null) animateTo(MapData.mx(loc.getLongitude()), MapData.my(loc.getLatitude()),
                    MapData.autoZoom(loc.hasSpeed() ? loc.getSpeed() * 3.6f : 0, junctionDist()));
            invalidate();
            return;
        }
        if (sel != null && bubble.contains(lx, ly)) {
            Object[] r = sel;
            sel = null;
            invalidate();
            ls.onNavigate((Double) r[4], (Double) r[5], rowName(r));
            return;
        }
        // en yakın park işareti (28 px içinde)
        Object[] best = null;
        float bd = 28 * d * 28 * d;
        if ((zoom >= 13.5f || fuel) && route == null) {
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
        if (ufuk) return false;              // ufukta dokunmaları UfukHome karşılar
        sgd.onTouchEvent(e);
        if (!sgd.isInProgress()) gd.onTouchEvent(e);
        return true;
    }

    private float sx(double wx) {
        return (float) (cxs() + (wx - cx) * worldPx());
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
            float t = Math.min(1f, (System.currentTimeMillis() - animStart) / (float) (ufuk ? 1050 : ANIM));
            float e = ufuk ? t : t * (2 - t);     // ufukta sabit hızla kayar (saniyede bir gelen konumda nabız yapmasın)
            cx = ax0 + (ax1 - ax0) * e;
            cy = ay0 + (ay1 - ay0) * e;
            zoom = az0 + (az1 - az0) * e;
            rot = (float) (rot0 + RoutePlan.norm(rot1 - rot0) * e);
            if (t < 1f) postInvalidateDelayed(33);   // takipte ~30 kare/sn yeterli, işlemciyi yarıya indirir
            else animating = false;
        }
        if (!animating) rot = rot1 = headingUp() ? rot1 : 0;
        cover = ls.coverBottom(this);
        coverR = Math.max(0, Math.min(w / 2, ls.coverRight(this)));
        if (ufuk) ufukPrepare(w, h);
        else if (ufukFlat) ufukStyle();
        c.save();
        c.drawColor(style.land);
        if (data == null) {
            drawNoData(c, w, h);
            c.restore();
            return;
        }
        int z = Math.max((int) MIN_Z, Math.min((int) MAX_Z, Math.round(zoom)));
        double scale = Math.pow(2, zoom - z);
        double tsD = MapRender.TS * d * scale;
        float ts = (float) tsD;
        double n = 1 << z;
        double left = cx * n * tsD - cxs();      // dünya pikselinde sol kenar
        double top = cy * n * tsD - anchorY();
        int tx0 = (int) Math.floor(left / tsD), tx1 = (int) Math.floor((left + w) / tsD);
        int ty0 = (int) Math.floor(top / tsD), ty1 = (int) Math.floor((top + h) / tsD);
        float ay = anchorY();
        c.save();
        if (ufuk) {
            c.concat(persp);
            float D = ufukReach();
            tx0 = (int) Math.floor((left + cxs() - D) / tsD);
            tx1 = (int) Math.floor((left + cxs() + D) / tsD);
            ty0 = (int) Math.floor((top + ay - D) / tsD);
            ty1 = (int) Math.floor((top + ay + D) / tsD);
        }
        if (rot != 0) {
            c.rotate(-rot, cxs(), ay);
            float D = ufuk ? ufukReach() : (float) Math.hypot(Math.max(cxs(), w - cxs()), Math.max(ay, h - ay));
            tx0 = (int) Math.floor((left + cxs() - D) / tsD);
            tx1 = (int) Math.floor((left + cxs() + D) / tsD);
            ty0 = (int) Math.floor((top + ay - D) / tsD);
            ty1 = (int) Math.floor((top + ay + D) / tsD);
        }
        if (ufuk) {
            double rr = Math.toRadians(-rot);
            qcos = (float) Math.cos(rr);
            qsin = (float) Math.sin(rr);
        }
        int visibleTiles = Math.max(1, (tx1 - tx0 + 1) * (ty1 - ty0 + 1));
        if (ufuk) visibleTiles = Math.min(visibleTiles, 80);
        int targetCap = Math.max(128, visibleTiles * 2);
        if (tiles.maxSize() < targetCap) tiles.resize(targetCap);
        HashSet<Long> now = null;                          // yalnız eksik karo varsa kurulur (her karede değil)
        java.util.ArrayList<long[]> miss = null;
        for (int ty = ty0; ty <= ty1; ty++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                if (tx < 0 || ty < 0 || tx >= n || ty >= n) continue;
                float x = (float) (tx * tsD - left), y = (float) (ty * tsD - top);
                float x2 = (float) ((tx + 1) * tsD - left), y2 = (float) ((ty + 1) * tsD - top);
                if (ufuk && !inQ(x, y, x2, y2)) continue;   // perspektifte görünmeyen karo
                dst.set(x, y, x2, y2);
                long k = MapData.key(z, tx, ty);
                Bitmap b = tiles.get(k);
                if (b != null) {
                    c.drawBitmap(b, null, dst, bmp);
                    continue;
                }
                if (now == null) {
                    now = new HashSet<>();
                    miss = new java.util.ArrayList<>();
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
                        half.set(hx, hy, hx + ts / 2, hy + ts / 2);
                        c.drawBitmap(cb, null, half, bmp);
                    }
                }
            }
        }
        wanted = now == null ? java.util.Collections.<Long>emptySet() : now;
        if (miss != null) for (long[] m : miss) request((int) m[0], (int) m[1], (int) m[2]);
        ufukRoute = false;
        drawRoute(c);
        if (!ufuk) {
            if (route == null) drawPins(c);
            else drawDestOnly(c);
        }
        if (!ufuk) drawMe(c);
        c.restore();                         // döndürme sonu
        if (ufuk) {
            ufukFog(c, w, h);
            ufukOverlay(c, ay);
            c.restore();
            return;                          // yazılar ve düğmeler UfukHome'da
        }
        c.save();
        c.scale(d, d);                       // düğmeler, kartlar ve baloncuk tasarım birimiyle çizilir
        float vw = (w - coverR) / d;        // sağdaki yüzen sütunun açık bıraktığı genişlik
        if (!extreme) {
            drawButtons(c, vw, h / d);
            drawBubble(c, w / d);
        }
        float visibleHeight = h / d - cover / d;
        if (!extreme && route != null) drawNavCards(c, vw, visibleHeight);
        String mapDescription = route == null ? "Harita" : "Harita · Rota açık";
        if (!mapDescription.contentEquals(getContentDescription() == null ? "" : getContentDescription())) {
            setContentDescription(mapDescription);
        }
        if (!extreme) drawSpeed(c, visibleHeight);
        c.restore();
        if (!extreme) {
            p.setTypeface(UfukFont.reg());
            p.setTextSize(10f * d);
            p.setTextAlign(Paint.Align.RIGHT);
            p.setColor(style == MapRender.DAY ? 0x99000000 : 0x99FFFFFF);
            c.drawText("© OpenStreetMap", w - coverR - 8 * d, h - cover - 6 * d, p);
        }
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
                Bitmap b0 = null;
                if (need) {
                    TileDisk dk = (s == MapRender.DAY || s == MapRender.NIGHT) ? disk : null;   // ufuk paletleri diske yazılmaz
                    boolean night = s == MapRender.NIGHT;
                    if (dk != null) b0 = dk.read(night, z, tx, ty, null);
                    if (b0 == null) {
                        long t0 = Perf.now();
                        b0 = render.render(md, s, z, tx, ty, d, null);
                        if (dk != null) dk.write(night, z, tx, ty, b0, Perf.now() - t0);
                    }
                }
                final Bitmap b = b0;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        pending.remove(k);
                        if (!isAttachedToWindow()) return;   // görünüm kapandıysa karoyu tutma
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
        c.drawText("Harita verisi yok", cxs(), cy0 - 10 * d, p);
        p.setTextSize(12f * d);
        c.drawText(noDataWhy, cxs(), cy0 + 12 * d, p);
        c.save();
        c.scale(d, d);
        drawButtons(c, (w - coverR) / d, h / d);
        c.restore();
    }

    private void drawPins(Canvas c) {
        int w = getWidth(), h = getHeight() - cover;
        if (fuel) {
            drawFuelPins(c, w, h);
        } else if (zoom >= 13.5f) {
            float rad = (zoom >= 15.5f ? 10f : 8f) * d;
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UfukFont.semi());
            p.setTextSize(rad * 1.3f);
            double ws = worldPx(), cxp = cxs() - cx * ws, cyp = anchorY() - cy * ws;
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
        drawDestOnly(c);
    }

    /** Benzin istasyonu işareti: turuncu daire içinde pompa. */
    private void drawFuelPins(Canvas c, int w, int h) {
        float rad = (zoom >= 14f ? 12f : 10f) * d;
        double ws = worldPx(), cxp = cxs() - cx * ws, cyp = anchorY() - cy * ws;
        for (int i = 0; i < pinRows.length; i++) {
            float x = (float) (cxp + pinX[i] * ws), y = (float) (cyp + pinY[i] * ws);
            if (x < -20 * d || y < -20 * d || x > w + 20 * d || y > h + 20 * d) continue;
            boolean on = sel == pinRows[i];
            float r = on ? rad * 1.3f : rad;
            p.setColor(0xFFFFFFFF);
            c.drawCircle(x, y, r + 1.5f * d, p);
            p.setColor(on ? 0xFFEA580C : 0xFFF59E0B);
            c.drawCircle(x, y, r, p);
            // pompa: gövde + hortum
            float u = r / 10f;
            p.setColor(0xFFFFFFFF);
            c.drawRect(x - 4.5f * u, y - 5.5f * u, x + 2f * u, y + 5.5f * u, p);
            p.setColor(on ? 0xFFEA580C : 0xFFF59E0B);
            c.drawRect(x - 3f * u, y - 4f * u, x + 0.5f * u, y - 1f * u, p);
            p.setColor(0xFFFFFFFF);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * u);
            c.drawLine(x + 2f * u, y - 3f * u, x + 4.5f * u, y - 1f * u, p);
            c.drawLine(x + 4.5f * u, y - 1f * u, x + 4.5f * u, y + 3.5f * u, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** Listeden seçilen istasyonu haritada vurgula ve baloncuğunu aç. */
    void select(Object[] row) {
        sel = row;
        invalidate();
    }

    private void drawDestOnly(Canvas c) {
        if (!Double.isNaN(destLat)) {
            float x0 = sx(MapData.mx(destLon)), y0 = sy(MapData.my(destLat)), x = 0, y = 0;
            c.save();
            c.translate(x0, y0);
            c.scale(d, d);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(x, y - 16, 10.5f, p);
            p.setColor(0xFFE53935);
            c.drawCircle(x, y - 16, 9f, p);
            Path t = tmpPath;
            t.rewind();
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

    /** Rotanın kalan kısmı: koyu kenarlı mavi çizgi. */
    private void drawRoute(Canvas c) {
        if (route == null || rX.length < 2) return;
        double ws = worldPx(), ox = cxs() - cx * ws, oy = anchorY() - cy * ws;
        int i0 = ns != null ? Math.min(route.indexAt(ns.progress), rX.length - 2) : 0;
        routePath.rewind();
        float lx, ly;
        if (ns != null && ns.snapLat != 0 && ns.offM < NavSession.OFF_ROUTE_M) {
            lx = (float) (ox + MapData.mx(ns.snapLon) * ws);
            ly = (float) (oy + MapData.my(ns.snapLat) * ws);
        } else {
            lx = (float) (ox + rX[i0] * ws);
            ly = (float) (oy + rY[i0] * ws);
        }
        routePath.moveTo(lx, ly);
        routePts.reset();
        routePts.move(lx, ly);
        pastPath.rewind();
        pastPts.reset();
        if (ufuk && ns != null && i0 > 0 && route.cum != null) {
            // son 3 km: sönük çizilir, ilerleme bir bakışta görünsün
            double back = ns.progress - 3000;
            int j = i0;
            while (j > 0 && route.cum[j] > back) j--;
            pastPath.moveTo((float) (ox + rX[j] * ws), (float) (oy + rY[j] * ws));
            pastPts.move((float) (ox + rX[j] * ws), (float) (oy + rY[j] * ws));
            for (int k = j + 1; k <= i0; k++) {
                pastPath.lineTo((float) (ox + rX[k] * ws), (float) (oy + rY[k] * ws));
                pastPts.line((float) (ox + rX[k] * ws), (float) (oy + rY[k] * ws));
            }
            pastPath.lineTo(lx, ly);
            pastPts.line(lx, ly);
        }
        float minStep = 2 * d;
        // yalnız ekrana (dönme payıyla) değen parçalar yola eklenir: yakın zumda uzun rotanın binlerce
        // noktası her karede çizgiye çevrilmez
        float m = (float) Math.hypot(getWidth(), getHeight());
        float vx0 = cxs() - m, vx1 = cxs() + m, vy0 = anchorY() - m, vy1 = anchorY() + m;
        boolean pen = true;
        for (int i = i0 + 1; i < rX.length; i++) {
            float x = (float) (ox + rX[i] * ws), y = (float) (oy + rY[i] * ws);
            boolean out = (x < vx0 && lx < vx0) || (x > vx1 && lx > vx1) || (y < vy0 && ly < vy0) || (y > vy1 && ly > vy1);
            if (out) {
                pen = false;
            } else {
                if (i < rX.length - 1 && pen && Math.abs(x - lx) < minStep && Math.abs(y - ly) < minStep) continue;
                if (!pen) {
                    routePath.moveTo(lx, ly);
                    routePts.move(lx, ly);
                }
                routePath.lineTo(x, y);
                routePts.line(x, y);
                pen = true;
            }
            lx = x;
            ly = y;
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        if (ufuk) {                       // perspektifte çizgi ekranda ayrıca çizilir (ufukOverlay)
            ufukRoute = true;
            p.setStyle(Paint.Style.FILL);
            return;
        }
        if (ufukFlat && upal != null) {
            p.setColor(Ufuk.alpha(upal.route, 0x50));
            p.setStrokeWidth(26 * d);
            c.drawPath(routePath, p);
            p.setColor(upal.route);
            p.setStrokeWidth(10 * d);
            c.drawPath(routePath, p);
            p.setColor(upal.routeHi);
            p.setStrokeWidth(3.5f * d);
            c.drawPath(routePath, p);
            p.setStyle(Paint.Style.FILL);
            return;
        }
        p.setColor(extreme ? 0xFF0E7490 : 0xFF1546B8);
        p.setStrokeWidth(12 * d);
        c.drawPath(routePath, p);
        p.setColor(extreme ? 0xFF22D3EE : 0xFF3D8BFF);
        p.setStrokeWidth(8 * d);
        c.drawPath(routePath, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Dönüş kartı (sol üst) ve alt bilgi çubuğu (varış, süre, mesafe, durdur). Tasarım biriminde. */
    private void drawNavCards(Canvas c, float w, float visibleHeight) {
        RoutePlan.Man m = ns != null ? ns.nextMan() : (route.mans.isEmpty() ? null : route.mans.get(0));
        double dist = ns != null ? ns.distToNext() : (m != null ? m.at : 0);
        // dönüş kartı
        boolean hasDest = route.destName != null && !route.destName.trim().isEmpty();
        float L = 16, T = 16, W = Math.min(540, w * 0.56f), H = hasDest ? 182 : 148;
        float topPad = hasDest ? 34 : 0;
        tmpR.set(L, T, L + W, T + H);
        if (!extreme) {
            Theme.glass(c, p, tmpR, Theme.R_CARD, 1, false);
        } else {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xA605070B);
            c.drawRoundRect(tmpR, Theme.R_CARD, Theme.R_CARD, p);
        }
        if (hasDest) {
            p.setColor(0xFFE2C478);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Theme.bold());
            p.setTextSize(22);
            c.drawText(ellipsize("Hedef: " + route.destName.trim(), W - 36), L + 18, T + 31, p);
        }
        if (m != null) {
            drawManIcon(c, m, L + 64, T + topPad + (H - topPad) / 2, 108);
            p.setColor(Theme.TXT1);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Theme.bold());
            Theme.tabular(p, true);
            boolean arrived = ns != null && ns.arrived;
            p.setTextSize(42);
            c.drawText(arrived ? "Vardınız" : RoutePlan.distShort(dist), L + 128, T + topPad + 58, p);
            Theme.tabular(p, false);
            p.setTypeface(Theme.bold());
            p.setColor(Theme.TXT1);
            p.setTextSize(28);
            String sub = arrived ? route.destName : (m.road != null && !m.road.isEmpty() ? m.road : m.verb());
            c.drawText(ellipsize(sub, W - 142), L + 128, T + topPad + 112, p);
        }
        // alt çubuk
        double remS = ns != null ? ns.remainingS() : route.timeS, remM = ns != null ? ns.remainingM() : route.length;
        etaDate.setTime(System.currentTimeMillis() + (long) (remS * 1000));
        String eta = etaFmt.format(etaDate);
        String dur = RoutePlan.durShort(remS);
        float fullW = getWidth() / d;
        float bw = Math.min(460, fullW - 120), bh = 66;
        float bl = (fullW - bw) / 2, bt = visibleHeight - bh - BOTTOM_MARGIN;
        if (loc != null) {
            float summaryLeft = SPEED_LEFT + SPEED_MAX_WIDTH + HUD_GAP;
            if (summaryLeft + bw <= fullW - BOTTOM_MARGIN) {
                bl = Math.max(bl, summaryLeft);
            } else {
                bt -= SPEED_HEIGHT + HUD_GAP;
            }
        }
        tmpR.set(bl, bt, bl + bw, bt + bh);
        Theme.glass(c, p, tmpR, Theme.R_CARD, 1, false);
        int txt = Theme.TXT1, dim = Theme.TXT3;
        Theme.tabular(p, true);
        String[] big = {eta, dur, RoutePlan.distShort(remM)};
        String[] small = {"VARIŞ", "SÜRE", "MESAFE"};
        float colW = (bw - 70) / 3;
        p.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 3; i++) {
            float x = bl + colW * i + colW / 2;
            p.setTypeface(Theme.medium());
            p.setTextSize(24);
            p.setColor(i == 0 ? Theme.GREEN : txt);
            c.drawText(big[i], x, bt + 34, p);
            p.setTypeface(Theme.medium());
            p.setTextSize(11);
            p.setColor(dim);
            c.drawText(small[i], x, bt + 54, p);
        }
        Theme.tabular(p, false);
        btnStop.set(bl + bw - 60, bt + 9, bl + bw - 12, bt + bh - 9);
        p.setColor(Theme.RED);
        c.drawRoundRect(btnStop, 12, 12, p);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3.5f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float sx0 = btnStop.centerX(), sy0 = btnStop.centerY();
        c.drawLine(sx0 - 9, sy0 - 9, sx0 + 9, sy0 + 9, p);
        c.drawLine(sx0 + 9, sy0 - 9, sx0 - 9, sy0 + 9, p);
        p.setStyle(Paint.Style.FILL);
    }

    private final RectF tmpR = new RectF();
    private boolean extreme;

    void setExtreme(boolean on) {
        if (extreme == on) return;
        extreme = on;
        invalidate();
    }

    RoutePlan route() { return route; }
    NavSession navSession() { return ns; }

    /** Extreme Modu: tünelde buz mavisi, hız aşımında kehribar-kırmızı, normalde belirgin camgöbeği Ambient Frame. */
    private void drawAmbientEdge(Canvas c, int w, int h) {
        Drive dr = Drive.get(getContext());
        RoadIndex.Result rd = dr.road;
        int lim = rd != null ? rd.limit : 0;
        boolean hasLim = lim > 0 && lim < 255;
        boolean over = hasLim && dr.kmh > lim + 3;
        boolean tunnel = rd != null && rd.tunnel;
        int col = tunnel ? 0xEE38BDF8 : (over ? 0xEEF59E0B : 0xCC22D3EE);
        int haloCol = tunnel ? 0x3338BDF8 : (over ? 0x33F59E0B : 0x2622D3EE);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(9f * d);
        p.setColor(haloCol);
        c.drawRect(4.5f * d, 4.5f * d, w - 4.5f * d, h - 4.5f * d, p);
        float sw = 2.8f * d;
        p.setStrokeWidth(sw);
        p.setColor(col);
        c.drawRect(sw * 0.5f, sw * 0.5f, w - sw * 0.5f, h - sw * 0.5f, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Hız ve hız sınırı rozeti (sol alt, cam kart; Extreme modda kutusuz dev İsviçre tipografisi). */
    private void drawSpeed(Canvas c, float visibleHeight) {
        if (loc == null) { btnSpeed.setEmpty(); return; }
        Drive dr = Drive.get(getContext());
        RoadIndex.Result rd = dr.road;
        int lim = rd != null ? rd.limit : 0;
        boolean hasLim = lim > 0 && lim < 255;
        int kmh = (int) Math.round(Math.max(0, dr.kmh));
        boolean highwayStealth = extreme && kmh >= 100;
        float bw = hasLim ? (highwayStealth ? 248 : SPEED_MAX_WIDTH) : (highwayStealth ? 156 : 116);
        float bh = extreme ? (highwayStealth ? 120 : 104) : SPEED_HEIGHT;
        float l = SPEED_LEFT;
        float b = visibleHeight - BOTTOM_MARGIN;
        btnSpeed.set(l, b - bh, l + bw, b);
        if (!extreme) {
            Theme.glass(c, p, btnSpeed, Theme.R_CARD, 1, false);
        }
        boolean over = hasLim && kmh > lim + 3;
        p.setTextAlign(Paint.Align.CENTER);
        Theme.tabular(p, true);
        p.setTypeface(Theme.light());
        p.setTextSize(extreme ? (highwayStealth ? 72 : 60) : 46);
        p.setColor(over ? Theme.AMBER : (extreme ? 0xFFFFFFFF : Theme.TXT1));
        float spdX = l + (highwayStealth ? 76 : 58);
        c.drawText(String.valueOf(kmh), spdX, b - (extreme ? 34 : 40), p);
        p.setTypeface(Theme.medium());
        p.setTextSize(13);
        p.setColor(extreme ? 0xFF67E8F9 : Theme.TXT3);
        c.drawText("km/sa", spdX, b - 16, p);
        if (hasLim) {
            if (!extreme) {
                p.setColor(Theme.STROKE);
                c.drawRect(l + 116, b - bh + 16, l + 117, b - 16, p);
            }
            float cx0 = l + (highwayStealth ? 182 : 158), cy0 = b - bh / 2 - (rd.ref != null && !rd.ref.isEmpty() ? 10 : 0), r = highwayStealth ? 30 : 26;
            p.setColor(0xFFFFFFFF);
            c.drawCircle(cx0, cy0, r, p);
            p.setColor(0xFFE11D2A);
            c.drawCircle(cx0, cy0, r, p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(cx0, cy0, r - 5, p);
            p.setColor(0xFF111111);
            p.setTypeface(Theme.bold());
            p.setTextSize(lim >= 100 ? 19 : 22);
            c.drawText(String.valueOf(lim), cx0, cy0 + 7, p);
            if (rd.ref != null && !rd.ref.isEmpty()) {
                String ref = rd.ref.length() > 7 ? rd.ref.substring(0, 7) : rd.ref;
                p.setTextSize(12);
                float tw = p.measureText(ref) + 12;
                boolean auto = ref.startsWith("A");
                p.setColor(auto ? 0xFF1D4ED8 : 0xFFF5C518);
                c.drawRoundRect(cx0 - tw / 2, cy0 + r + 3, cx0 + tw / 2, cy0 + r + 20, 4, 4, p);
                p.setColor(auto ? 0xFFFFFFFF : 0xFF111111);
                c.drawText(ref, cx0, cy0 + r + 16, p);
            }
        }
        Theme.tabular(p, false);
        p.setTypeface(UfukFont.reg());
    }

    private String ellipsize(String s, float maxW) {
        if (p.measureText(s) <= maxW) return s;
        while (s.length() > 1 && p.measureText(s + "…") > maxW) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    // manevra simgesi çizgileri (birim kare, sağa dönüş; sola dönüşte x aynalanır)
    private static final float[][] M_SLIGHT = {{0, .45f}, {0, .08f}, {.3f, -.3f}};
    private static final float[][] M_KEEP = {{0, .45f}, {0, .12f}, {.16f, -.38f}};
    private static final float[][] M_SHARP = {{-.12f, .45f}, {-.12f, -.32f}, {.28f, .22f}};
    private static final float[][] M_UTURN = {{.2f, .45f}, {.2f, -.15f}, {.1f, -.33f}, {-.1f, -.33f}, {-.2f, -.15f}, {-.2f, .22f}};
    private static final float[][] M_TURN = {{0, .45f}, {0, -.05f}, {.36f, -.05f}};

    /** Manevra simgesi (beyaz), merkez (x,y), boyut sz. */
    private int manOverride;

    /** Manevra simgesini başka bir görünüm (UfukHome) için verilen renkle çizer. */
    void drawManeuver(Canvas c, RoutePlan.Man m, float x, float y, float sz, int color) {
        manOverride = color;
        try {
            drawManIcon(c, m, x, y, sz);
        } finally {
            manOverride = 0;
            p.setStyle(Paint.Style.FILL);
        }
    }

    private void drawManIcon(Canvas c, RoutePlan.Man m, float x, float y, float sz) {
        float k = m.right ? 1 : -1;
        float[][] pts;
        switch (m.type) {
            case RoutePlan.SLIGHT:
            case RoutePlan.EXIT:
                pts = M_SLIGHT;
                break;
            case RoutePlan.KEEP:
                pts = M_KEEP;
                break;
            case RoutePlan.SHARP:
                pts = M_SHARP;
                break;
            case RoutePlan.UTURN:
                k = -k;
                pts = M_UTURN;
                break;
            case RoutePlan.ROUND:
            case RoutePlan.ARRIVE:
                pts = null;
                break;
            default:
                pts = M_TURN;
        }
        p.setColor(manOverride != 0 ? manOverride : (extreme ? 0xFF22D3EE : Theme.AMBER));
        if (m.type == RoutePlan.ARRIVE) {
            c.drawCircle(x, y - sz * .14f, sz * .2f, p);
            Path t = tmpPath;
            t.rewind();
            t.moveTo(x - sz * .17f, y - sz * .04f);
            t.lineTo(x + sz * .17f, y - sz * .04f);
            t.lineTo(x, y + sz * .38f);
            t.close();
            c.drawPath(t, p);
            p.setColor(0xFF141922);
            c.drawCircle(x, y - sz * .14f, sz * .08f, p);
            return;
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(sz * .115f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        if (m.type == RoutePlan.ROUND) {
            c.drawCircle(x, y - sz * .08f, sz * .22f, p);
            c.drawLine(x, y + sz * .45f, x, y + sz * .14f, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UfukFont.semi());
            p.setTextSize(sz * .28f);
            c.drawText(String.valueOf(m.exit), x, y - sz * .08f + sz * .1f, p);
            return;
        }
        float[] e = pts[pts.length - 1], b = pts[pts.length - 2];
        double ang = Math.atan2(e[1] - b[1], k * (e[0] - b[0]));
        float hx = x + k * e[0] * sz, hy = y + e[1] * sz;
        // ok ucunu çizginin içine al
        float back = sz * .12f;
        float bx = (float) (hx - Math.cos(ang) * back), by = (float) (hy - Math.sin(ang) * back);
        Path line = tmpPath;
        line.rewind();
        line.moveTo(x + k * pts[0][0] * sz, y + pts[0][1] * sz);
        for (int i = 1; i < pts.length - 1; i++) line.lineTo(x + k * pts[i][0] * sz, y + pts[i][1] * sz);
        line.lineTo(bx, by);
        c.drawPath(line, p);
        p.setStyle(Paint.Style.FILL);
        float hl = sz * .24f, hw = sz * .2f;
        Path head = headPath;
        head.rewind();
        head.moveTo(hx + (float) Math.cos(ang) * hl * .3f, hy + (float) Math.sin(ang) * hl * .3f);
        head.lineTo((float) (hx - Math.cos(ang) * hl * .7f - Math.sin(ang) * hw), (float) (hy - Math.sin(ang) * hl * .7f + Math.cos(ang) * hw));
        head.lineTo((float) (hx - Math.cos(ang) * hl * .7f + Math.sin(ang) * hw), (float) (hy - Math.sin(ang) * hl * .7f - Math.cos(ang) * hw));
        head.close();
        c.drawPath(head, p);
    }

    private void drawMe(Canvas c) {
        if (loc == null) return;
        float x = sx(MapData.mx(meLon())), y = sy(MapData.my(meLat()));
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
        if (ufuk) c.scale(1.7f, 1.7f);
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
        p.setColor(ufuk && upal != null ? upal.txt : 0xFF2F7CF6);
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
        Theme.glass(c, p, r, Theme.R_BTN, 1, false);
        p.setStyle(Paint.Style.FILL);
        return Theme.TXT1;
    }

    private void drawFuelExit(Canvas c) {
        float left = 16 + Dims.SEARCH_W + 12;
        btnExitFuel.set(left, 16, left + Dims.SEARCH_H, 16 + Dims.SEARCH_H);
        p.setColor(btnBg(c, btnExitFuel));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.6f);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int x = -1; x <= 1; x += 2) {
            for (int y = -1; y <= 1; y += 2) {
                float cx = btnExitFuel.centerX() + x * 11;
                float cy = btnExitFuel.centerY() + y * 11;
                c.drawLine(cx, cy, cx - x * 5, cy, p);
                c.drawLine(cx, cy, cx, cy - y * 5, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** Konuma dön simgesi: hedef dairesi. */
    private void centerIcon(Canvas c, RectF r) {
        btnBg(c, r);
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
        p.setColor(btnBg(c, r));
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UfukFont.semi());
        p.setTextSize(ts);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(label, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2, p);
    }

    private void drawButtons(Canvas c, float w, float h) {
        float vis = h - cover / d;
        float bs = 52, m = 14;
        if (exitFuelMap != null) drawFuelExit(c);
        float rw = getWidth() / d;
        float mid = Math.max(vis * 0.58f, 364f);
        btnPlus.set(rw - m - bs, mid - bs - 4, rw - m, mid - 4);
        btnMinus.set(rw - m - bs, mid + 4, rw - m, mid + bs + 4);
        roundBtn(c, btnPlus, "+", 28);
        roundBtn(c, btnMinus, "−", 28);
        float cy0 = vis - BOTTOM_MARGIN - (loc != null ? SPEED_HEIGHT + 12 : 0);
        btnCenter.set(SPEED_LEFT, cy0 - bs, SPEED_LEFT + bs, cy0);
        centerIcon(c, btnCenter);
        if (!fuel) {
            // durum noktası (yazısız): yeşil açık, kırmızı kapalı; dokununca değişir
            float cardWidth = route != null ? Math.min(440, w * 0.52f) : Dims.SEARCH_W;
            float r = 9, cxr = 16 + cardWidth + 18 + r;
            float cyr = 16 + (route != null ? 128 : Dims.SEARCH_H) / 2f;
            btnRadar.set(cxr - 20, cyr - 20, cxr + 20, cyr + 20);
            ls.positionMapMode((btnRadar.right + 4) * d, cyr * d);
            boolean on = Drive.get(getContext()).radarOn();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x66000000);
            c.drawCircle(cxr, cyr + 1.5f, r + 2.5f, p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(cxr, cyr, r + 2f, p);
            p.setColor(on ? 0xFF22C55E : 0xFFEF4444);
            c.drawCircle(cxr, cyr, r, p);
        } else {
            btnRadar.setEmpty();
            ls.positionMapMode(-1, 0);
        }
    }

    private void drawBubble(Canvas c, float w) {
        bubble.setEmpty();
        if (sel == null) return;
        float x = sx(MapData.mx((Double) sel[5])) / d, y = sy(MapData.my((Double) sel[4])) / d;
        String name = rowName(sel);
        if (name.length() > 34) name = name.substring(0, 33) + "…";
        String sub = fuel ? (((String) sel[2]).isEmpty() ? (Boolean) sel[3] ? "24 saat açık" : "Benzin istasyonu" : (String) sel[2])
                : ParkActivity.typeLabel((Integer) sel[0]);
        if (loc != null) sub += " · " + ParkActivity.km(ParkData.dist(loc.getLatitude(), loc.getLongitude(), (Double) sel[4], (Double) sel[5]));
        p.setTypeface(UfukFont.semi());
        p.setTextSize(16);
        float tw = Math.max(p.measureText(name), 120);
        p.setTypeface(UfukFont.reg());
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
        p.setTypeface(UfukFont.semi());
        p.setTextSize(16);
        c.drawText(name, l + 14, t + 25, p);
        p.setColor(0xFF6B655C);
        p.setTypeface(UfukFont.reg());
        p.setTextSize(13);
        c.drawText(sub, l + 14, t + 45, p);
        tmpR.set(l + bw - 70, t + 10, l + bw - 10, t + bh - 10);
        p.setColor(0xFF2F7CF6);
        c.drawRoundRect(tmpR, 10, 10, p);
        p.setColor(0xFFFFFFFF);
        p.setTypeface(UfukFont.semi());
        p.setTextSize(15);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText("Git", tmpR.centerX(), tmpR.centerY() + 5, p);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        final MapData md = data;
        if (md != null) bg.post(new Runnable() {     // sıradaki çizimler bittikten sonra dosyayı kapat
            @Override
            public void run() {
                md.close();
            }
        });
        thread.quitSafely();
        release();                         // benzin sayfası kapanınca karolar hemen bırakılsın
    }
}
