package tr.rx300.launcher;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Ufuk tasarımında ana ekranın bütün yazı ve düğmeleri (haritanın üstünde tek görünüm).
 * Üst: gökyüzü (saat ya da dönüş talimatı, hız, varış), ortada ufuk çizgisi, alt: klima şeridi.
 * Kutu yok: dokunulacak yerler ince çizgi / halka / altı çizili yazı.
 * Koordinatlar 1280×720 tasarımına göre, u = genişlik / 1280 ile ölçeklenir.
 */
final class UfukHome extends View {
    static final float HZ = 250;          // ufuk çizgisinin tasarım yüksekliği

    private final MainActivity a;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        UfukFont.tnum(p);
    }
    private final Path path = new Path();
    private final RectF r = new RectF();
    private float u = 1, ox, offX, offY;
    private Ufuk.Pal pal;
    private Shader skyShader, glowShader, fadeShader, alertShader;
    private int shaderKey;
    private final Typeface thin = UfukFont.thin();
    private final Typeface light = UfukFont.light();
    private final Typeface reg = UfukFont.reg();
    private final Typeface med = UfukFont.med();
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.GERMANY);
    private final SimpleDateFormat date = new SimpleDateFormat("EEEE d MMMM", new Locale("tr", "TR"));
    private final SimpleDateFormat eta = new SimpleDateFormat("HH:mm", Locale.GERMANY);
    private final SimpleDateFormat dateEn = new SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH);
    private final Date now = new Date();

    static final int PAGE_HOME = 0, PAGE_MENU = 1, PAGE_PALETTE = 2;

    /** Ufuk şeridi (note) yalnız ana sayfada çizilir; menü/palet açıkken bildirim başka yolla gösterilmeli. */
    boolean onHomePage() {
        return page == PAGE_HOME;
    }
    private int page = PAGE_HOME;

    // dokunma bölgeleri (tasarım biriminde)
    private static final int H_NEREYE = 1, H_EV = 2, H_IS = 3, H_MUSIC = 4, H_MODE = 5, H_RADAR = 6, H_SPEED = 7,
            H_STOP = 8, H_PLUS = 9, H_MINUS = 10, H_LOC = 11, H_POWER = 12, H_TL = 13, H_TR = 14, H_FAN = 15,
            H_AUTO = 16, H_AC = 17, H_MENU = 18, H_MIC = 19, H_CLOSE = 20, H_NAVSES = 25;
    private static final int H_NP = 21, H_PREV = 22, H_PLAY = 23, H_NEXT = 24, H_SRC_MUSIC = 26, H_SRC_RADIO = 27;
    private static final int H_ITEM = 100, H_PMODE = 200, H_PDAY = 300, H_PNIGHT = 400;
    private final int[] hitId = new int[64];
    private final RectF[] hitR = new RectF[64];
    private int hits;
    private int downId = -1;
    private long downAt;

    UfukHome(MainActivity a) {
        super(a);
        this.a = a;
        for (int i = 0; i < hitR.length; i++) hitR[i] = new RectF();
        setContentDescription("Ana ekran");
    }

    int horizonPx() {
        return Math.round(HZ * u);
    }

    void setPage(int pg) {
        page = pg;
        invalidate();
    }

    boolean back() {
        if (page != PAGE_HOME) {
            setPage(PAGE_HOME);
            return true;
        }
        return false;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        // durum ve gezinme çubukları görünürse yükseklik 720'den az kalır: küçük olan ölçek, yatayda ortala
        u = Math.min(w / 1280f, h / 720f);
        ox = (w - 1280 * u) / 2f;
        shaderKey = 0;
        if (a.map != null) a.map.setUfuk(true, horizonPx());
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            invalidate();
            postDelayed(this, 500);
        }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        post(tick);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------ çizim
    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0) return;
        Ufuk.Pal pl = Ufuk.pal(getContext());
        if (pl != pal) {
            pal = pl;
            shaderKey = 0;
            if (a.map != null) a.map.invalidate();
        }
        prepareShaders(w, h);
        hits = 0;
        float hz = HZ * u;
        // gökyüzü
        p.setShader(skyShader);
        c.drawRect(0, 0, w, hz, p);
        // tünelde gökyüzü yavaşça kararır, çıkınca açılır
        RoadIndex.Result trd = Drive.get(getContext()).road;
        float tgt = trd != null && trd.tunnel && Drive.get(getContext()).kmh > 15 ? 1f : 0f;
        tunnelK += (tgt - tunnelK) * 0.08f;
        if (Math.abs(tgt - tunnelK) > 0.01f) postInvalidateDelayed(33);
        else tunnelK = tgt;
        if (tunnelK > 0.01f) {
            p.setColor(Ufuk.alpha(0xFF05070C, (int) (200 * tunnelK)));
            c.drawRect(0, 0, w, hz, p);
        }
        boolean alert = alert();
        float bd = (float) stepBend();
        // ışıltı virajın yönüne kayar
        c.save();
        c.translate(bd * w * 0.22f, 0);
        p.setShader(alert ? alertShader : glowShader);
        c.drawRect(-w * 0.3f, hz - 70 * u, w * 1.3f, hz + 70 * u, p);
        p.setShader(null);
        c.restore();
        int lineCol = alert ? Ufuk.RED : Ufuk.alpha(pal.acc, pal.dark ? 0x99 : 0x88);
        if (Math.abs(bd) < 0.003f) {
            p.setColor(lineCol);
            c.drawRect(0, hz - Math.max(1, u * 0.5f), w, hz + Math.max(1, u * 0.5f), p);
        } else {
            // yaklaşan viraj: çizgi virajın yönüne yatar ve o tarafta hafifçe yükselir
            float tilt = bd * 8 * u, bow = Math.abs(bd) * 30 * u, cx = w / 2f + bd * w * 0.28f;
            hzPath.reset();
            hzPath.moveTo(0, hz + tilt);
            hzPath.quadTo(cx, hz - 2 * bow, w, hz - tilt);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Ufuk.alpha(lineCol, 0x30));
            p.setStrokeWidth(6 * u * Math.min(1, Math.abs(bd) * 2));
            c.drawPath(hzPath, p);
            p.setColor(lineCol);
            p.setStrokeWidth(Math.max(1.5f, u * 1.2f));
            c.drawPath(hzPath, p);
            p.setStyle(Paint.Style.FILL);
        }

        if (page == PAGE_HOME) drawBeacon(c, hz);
        if (page == PAGE_HOME) drawNote(c, w, hz);

        c.save();
        c.translate(ox, 0);
        c.scale(u, u);
        offX = ox / u;
        offY = 0;
        if (page == PAGE_MENU) {
            drawMenu(c);
        } else if (page == PAGE_PALETTE) {
            drawPalette(c);
        } else {
            drawTop(c);
            drawMapRings(c);
            drawNowPlaying(c);
            drawJunction(c);
            text(c, "© OpenStreetMap", 1244, 592, 11, light, pal.faint, Paint.Align.RIGHT);
        }
        c.restore();
        // alt klima şeridi (her sayfada)
        p.setShader(fadeShader);
        c.drawRect(0, h - 150 * u, w, h, p);
        p.setShader(null);
        c.save();
        float oy = h - 720 * u;
        c.translate(ox, oy);
        c.scale(u, u);
        offX = ox / u;
        offY = oy / u;
        drawStrip(c);
        c.restore();
    }

    // ---------------------------------------------------------------- kısa bildirim şeridi
    private float tunnelK;
    private String noteTag, noteText;
    private long noteUntil, noteAt;
    private final RectF noteR = new RectF();

    /** Ufkun hemen altında kısa bildirim: etiket (TELEGRAM, REHBER, TÜNEL…) ve metin. */
    void note(String tag, String text, long ms) {
        noteTag = tag;
        noteText = text;
        noteAt = android.os.SystemClock.uptimeMillis();
        noteUntil = noteAt + ms;
        invalidate();
    }

    private void drawNote(Canvas c, int w, float hz) {
        if (noteText == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now > noteUntil + 400) {
            noteText = null;
            return;
        }
        float k = Math.min(1f, (now - noteAt) / 250f) * Math.min(1f, Math.max(0f, (noteUntil + 400 - now) / 400f));
        float sz = 17 * u, tsz = 12 * u;
        String body = ellipsize(noteText, 760 * u, sz, med);
        float tagW = tw(noteTag, tsz, med), bodyW = tw(body, sz, med);
        float total = tagW + 18 * u + bodyW, x0 = (w - total) / 2f, y = hz + 44 * u - (1 - k) * 8 * u;
        noteR.set(x0 - 18 * u, y - 26 * u, x0 + total + 18 * u, y + 12 * u);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ufuk.alpha(pal.dark ? pal.ground : 0xFFFFFFFF, (int) (0xEE * k)));
        c.drawRoundRect(noteR, 19 * u, 19 * u, p);
        int tagCol = "TELEGRAM".equals(noteTag) ? 0xFF2AABEE : "TÜNEL".equals(noteTag) || "TUNNEL".equals(noteTag) ? pal.warm : pal.acc;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * u);
        p.setColor(Ufuk.alpha(tagCol, (int) (0xAA * k)));
        c.drawRoundRect(noteR, 19 * u, 19 * u, p);
        p.setStyle(Paint.Style.FILL);
        text(c, noteTag, x0, y - 1 * u, tsz, med, Ufuk.alpha(tagCol, (int) (255 * k)), Paint.Align.LEFT);
        text(c, body, x0 + tagW + 18 * u, y, sz, med, Ufuk.alpha(pal.txt, (int) (255 * k)), Paint.Align.LEFT);
        postInvalidateDelayed(33);
    }

    // ---------------------------------------------------------------- ufukta hedef işareti
    private final int[] side = new int[1];
    private Shader beamShader;
    private int beamKey;

    /** Hedef uzaktayken ufuk çizgisinde, hedefin olduğu yönde ince bir ışık sütunu; görüş dışındaysa kenarda ok. */
    private void drawBeacon(Canvas c, float hz) {
        if (a.map == null || a.navCtl == null) return;
        NavSession ns = a.navCtl.session;
        if (ns == null || ns.arrived || ns.plan == null) return;
        double rem = ns.remainingM();
        if (rem < 400) return;
        float x = a.map.horizonX(ns.plan.destLat, ns.plan.destLon, side);
        if (Float.isNaN(x)) return;
        int col = pal.route;
        String km = RoutePlan.distShort(rem);
        if (side[0] == 0) {
            float hgt = 46 * u;
            int key = col ^ (int) hz;
            if (beamShader == null || key != beamKey) {
                beamKey = key;
                beamShader = new LinearGradient(0, hz, 0, hz - hgt, new int[]{Ufuk.alpha(col, 0xE0), Ufuk.alpha(col, 0)}, null, Shader.TileMode.CLAMP);
            }
            p.setShader(beamShader);
            c.drawRect(x - 1.5f * u, hz - hgt, x + 1.5f * u, hz, p);
            p.setShader(null);
            p.setColor(Ufuk.alpha(col, 0x40));
            c.drawCircle(x, hz, 9 * u, p);
            p.setColor(col);
            c.drawCircle(x, hz, 4 * u, p);
            text(c, km, x, hz + 20 * u, 13 * u, med, Ufuk.mix(pal.txt, col, 0.35f), Paint.Align.CENTER);   // ufkun altında: yukarıdaki yazılarla çakışmasın
        } else {
            // görüş alanı dışında: kenarda ok (hedef arkada ya da yanda)
            float ex = side[0] < 0 ? 22 * u : getWidth() - 22 * u, sg = side[0];
            tri.rewind();
            tri.moveTo(ex + sg * 8 * u, hz);
            tri.lineTo(ex - sg * 4 * u, hz - 8 * u);
            tri.lineTo(ex - sg * 4 * u, hz + 8 * u);
            tri.close();
            p.setColor(col);
            c.drawPath(tri, p);
            text(c, km, ex - sg * 10 * u, hz + 20 * u, 13 * u, med, Ufuk.mix(pal.txt, col, 0.35f), side[0] < 0 ? Paint.Align.LEFT : Paint.Align.RIGHT);
        }
    }

    // ---------------------------------------------------------------- kavşak görünümü
    private final Path jApp = new Path(), jExit = new Path(), jClip = new Path();

    /** Dönüşe 160 m kala sağda yuvarlak, sade bir kuşbakışı: yaklaşma yukarı bakar, çıkış parlak. */
    private void drawJunction(Canvas c) {
        if (a.navCtl == null) return;
        NavSession ns = a.navCtl.session;
        if (ns == null || ns.arrived || ns.plan == null || ns.plan.lat == null || ns.plan.cum == null) return;
        RoutePlan pl = ns.plan;
        RoutePlan.Man m = ns.nextMan();
        double dist = ns.distToNext();
        if (m == null || dist > 160 || dist < 0) return;
        double[] T = HorizonBend.at(pl.lat, pl.lon, pl.cum, m.at);
        double b = HorizonBend.bearing(pl.lat, pl.lon, pl.cum, m.at - 40, m.at - 5);
        if (Double.isNaN(b)) return;
        double cb = Math.cos(Math.toRadians(b)), sb = Math.sin(Math.toRadians(b));
        double kx = 111320 * Math.cos(Math.toRadians(T[0])), ky = 110540;
        float cx = 1110, cy = 345, R = 78, k = R / 85f;       // 85 m yarıçap
        jApp.rewind();
        jExit.rewind();
        float ex = cx, ey = cy, pex = cx, pey = cy;
        boolean first = true, firstExit = true;
        for (double s = m.at - 90; s <= m.at + 90; s += 4) {
            if (s < 0 || s > pl.cum[pl.cum.length - 1]) continue;
            double[] q = HorizonBend.at(pl.lat, pl.lon, pl.cum, s);
            double e = (q[1] - T[1]) * kx, n = (q[0] - T[0]) * ky;
            float x = (float) (cx + (e * cb - n * sb) * k), y = (float) (cy - (e * sb + n * cb) * k);
            if (s <= m.at) {
                if (first) jApp.moveTo(x, y);
                else jApp.lineTo(x, y);
                first = false;
            }
            if (s >= m.at - 4) {
                if (firstExit) jExit.moveTo(x, y);
                else jExit.lineTo(x, y);
                firstExit = false;
                pex = ex;
                pey = ey;
                ex = x;
                ey = y;
            }
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ufuk.alpha(pal.ground, 0xE6));
        c.drawCircle(cx, cy, R, p);
        c.save();
        jClip.rewind();
        jClip.addCircle(cx, cy, R - 1, Path.Direction.CW);
        c.clipPath(jClip);
        stroke(Ufuk.alpha(pal.route, 0x70), 10);
        c.drawPath(jApp, p);
        stroke(pal.route, 10);
        c.drawPath(jExit, p);
        stroke(pal.routeHi, 3);
        c.drawPath(jExit, p);
        // çıkış ucunda ok başı
        float dx = ex - pex, dy = ey - pey, len = (float) Math.hypot(dx, dy);
        if (len > 0.1f) {
            dx /= len;
            dy /= len;
            tri.rewind();
            tri.moveTo(ex + dx * 12, ey + dy * 12);
            tri.lineTo(ex - dy * 10, ey + dx * 10);
            tri.lineTo(ex + dy * 10, ey - dx * 10);
            tri.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(pal.route);
            c.drawPath(tri, p);
        }
        // araç: yaklaşma çizgisinde, dönüşe kalan mesafe kadar aşağıda
        float carY = (float) (cy + Math.min(R, dist * k));
        p.setStyle(Paint.Style.FILL);
        p.setColor(pal.txt);
        c.drawCircle(cx, carY, 5, p);
        c.restore();
        stroke(pal.line, 1.2f);
        c.drawCircle(cx, cy, R, p);
        p.setStyle(Paint.Style.FILL);
        text(c, RoutePlan.distShort(dist), cx, cy + R + 22, 16, med, pal.txt, Paint.Align.CENTER);
    }

    // ---------------------------------------------------------------- yaklaşan viraj (Rolls-Royce'tan ilham)
    private final Path hzPath = new Path();
    private double bend, bendTarget;
    private long bendT, bendCalcT;

    /** Kıvrımı hedefe doğru yumuşakça ilerletir; hareket sürdükçe yeni kare ister. */
    private double stepBend() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - bendCalcT > 250) {
            bendCalcT = now;
            bendTarget = bendTarget();
        }
        bend = HorizonBend.ease(bend, bendTarget, bendT == 0 ? 16 : now - bendT);
        bendT = now;
        if (bendTarget == 0 && Math.abs(bend) < 0.003) bend = 0;
        if (Math.abs(bend - bendTarget) > 0.004) postInvalidateOnAnimation();
        return bend;
    }

    private double bendTarget() {
        if (page != PAGE_HOME || a.navCtl == null) return 0;
        NavSession ns = a.navCtl.session;
        if (ns == null || ns.arrived || ns.plan == null) return 0;
        try {
            return HorizonBend.target(ns.plan.lat, ns.plan.lon, ns.plan.cum, ns.progress);
        } catch (Throwable t) {
            return 0;
        }
    }

    private void prepareShaders(int w, int h) {
        int key = pal.skyTop ^ (w * 31) ^ (h * 17) ^ pal.ground;
        if (key == shaderKey && skyShader != null) return;
        shaderKey = key;
        float hz = HZ * u;
        skyShader = new LinearGradient(0, 0, 0, hz, pal.skyTop, pal.skyBot, Shader.TileMode.CLAMP);
        int glow = pal.dark ? Ufuk.alpha(0xFF50AAFF, 0x55) : 0xCCFFFFFF;
        glowShader = new RadialGradient(w / 2f, hz, w * 0.42f, new int[]{glow, Ufuk.alpha(glow, 0)}, null, Shader.TileMode.CLAMP);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(1f, 0.12f, w / 2f, hz);
        glowShader.setLocalMatrix(m);
        alertShader = new RadialGradient(w / 2f, hz, w * 0.42f, new int[]{0x99EF4444, 0x00EF4444}, null, Shader.TileMode.CLAMP);
        alertShader.setLocalMatrix(m);
        int g = pal.dark ? 0xFF04070D : pal.skyBot;
        fadeShader = new LinearGradient(0, h - 180 * u, 0, h,
                new int[]{Ufuk.alpha(g, 0), Ufuk.alpha(g, 0xCC), Ufuk.alpha(g, 0xFA)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
    }

    private void text(Canvas c, String s, float x, float y, float size, Typeface tf, int col, Paint.Align al) {
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(tf);
        p.setTextSize(size);
        p.setColor(col);
        p.setTextAlign(al);
        c.drawText(s, x, y, p);
    }

    private float tw(String s, float size, Typeface tf) {
        p.setTypeface(tf);
        p.setTextSize(size);
        return p.measureText(s);
    }

    private void hit(int id, float l, float t, float rr, float b) {
        if (hits >= hitR.length) return;
        hitId[hits] = id;
        hitR[hits].set(l + offX, t + offY, rr + offX, b + offY);
        hits++;
    }

    private void ring(Canvas c, float x, float y, float rad, int col, boolean pressed) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f);
        p.setColor(col);
        c.drawCircle(x, y, rad, p);
        if (pressed) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ufuk.alpha(col, 0x30));
            c.drawCircle(x, y, rad, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void stroke(int col, float wdt) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(wdt);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(col);
    }

    private void drawTop(Canvas c) {
        Drive dr = Drive.get(getContext());
        // müzik çizgisi
        MusicCard mc = a.music;
        String ttl = mc != null ? mc.uTitle() : null;
        float prog = mc != null ? mc.uProgress() : -1;
        p.setColor(pal.line);
        c.drawRect(40, 13, 1240, 15, p);
        if (prog >= 0) {
            p.setColor(pal.acc);
            c.drawRect(40, 13, 40 + 1200 * prog, 15, p);
        }
        hit(H_MUSIC, 30, 0, 600, 30);
        // gündüz/gece düğmesi + radar noktası
        boolean pd = downId == H_MODE;
        ring(c, 1190, 38, 20, pal.acc, pd);
        modeIcon(c, 1190, 38, Ufuk.mode(getContext()), pal.acc);
        hit(H_MODE, 1162, 10, 1216, 66);
        p.setColor(dr.radarOn() ? Ufuk.GREEN : Ufuk.RED);
        c.drawCircle(1234, 38, 6, p);
        hit(H_RADAR, 1218, 14, 1262, 62);

        // hız (sol)
        boolean hasLoc = dr.loc != null;
        int kmh = (int) Math.round(Math.max(0, dr.kmh));
        RoadIndex.Result rd = dr.road;
        int lim = rd != null ? rd.limit : 0;
        boolean hasLim = lim > 0 && lim < 255;
        boolean over = hasLim && kmh > lim + 3;
        text(c, hasLoc ? String.valueOf(kmh) : "–", 48, 150, 110, thin, over ? Ufuk.RED : (hasLoc ? pal.txt : pal.faint), Paint.Align.LEFT);
        text(c, Lang.t("km/sa", "km/h"), 54, 186, 18, light, pal.dim, Paint.Align.LEFT);
        if (hasLim) {
            float sx = 48 + tw(hasLoc ? String.valueOf(kmh) : "–", 110, thin) + 40;
            stroke(Ufuk.RED, 3);
            c.drawCircle(sx, 115, 23, p);
            p.setStyle(Paint.Style.FILL);
            text(c, String.valueOf(lim), sx, 121, lim >= 100 ? 16 : 18, med, pal.txt, Paint.Align.CENTER);
        }
        hit(H_SPEED, 30, 60, 300, 200);

        NavController nc = a.navCtl;
        NavSession ns = nc != null ? nc.session : null;
        RoutePlan plan = ns != null ? ns.plan : null;
        if (plan != null) drawNav(c, ns, plan);
        else drawIdle(c);
    }

    /** Radar yakında (açıksa) ya da hız sınırı aşıldı: ufuk kırmızı parlar. */
    private boolean alert() {
        Drive dr = Drive.get(getContext());
        RoadIndex.Result rd = dr.road;
        if (rd == null) return false;
        if (dr.radarOn() && rd.camDist >= 0 && rd.camDist < 800) return true;
        return rd.limit > 0 && rd.limit < 255 && dr.kmh > rd.limit + 3;     // hız yazısının kırmızısıyla aynı eşik
    }

    /** Radar uyarısı metni (yoksa null). */
    private String radarText() {
        Drive dr = Drive.get(getContext());
        RoadIndex.Result rd = dr.road;
        if (rd == null || !dr.radarOn() || rd.camDist < 0 || rd.camDist >= 800) return null;
        return "Radar  " + (int) (Math.round(rd.camDist / 10.0) * 10) + " m" + (rd.camLimit > 0 && rd.camLimit < 255 ? "  ·  sınır " + rd.camLimit : "");
    }

    private void drawIdle(Canvas c) {
        String rt = radarText();
        if (rt != null) {
            text(c, "Radar", 640, 120, 96, thin, Ufuk.RED, Paint.Align.CENTER);
            text(c, rt.substring(5).trim(), 640, 166, 26, light, Ufuk.RED, Paint.Align.CENTER);
            return;
        }
        long t = System.currentTimeMillis();
        now.setTime(t);
        text(c, clock.format(now), 640, 92, 84, thin, pal.txt, Paint.Align.CENTER);
        text(c, (Lang.en ? dateEn : date).format(now), 640, 124, 18, light, pal.dim, Paint.Align.CENTER);
        // Nereye? çizgisi
        boolean pn = downId == H_NEREYE;
        stroke(pal.acc, pn ? 2.5f : 1.2f);
        c.drawLine(440, 206, 840, 206, p);
        searchIcon(c, 462, 188, pal.acc);
        text(c, Lang.t("Nereye?", "Where to?"), 492, 196, 26, light, pal.txt, Paint.Align.LEFT);
        hit(H_NEREYE, 430, 150, 748, 222);
        homeIcon(c, 770, 188, downId == H_EV ? pal.acc : pal.dim);
        hit(H_EV, 750, 160, 790, 222);
        workIcon(c, 812, 190, downId == H_IS ? pal.acc : pal.dim);
        hit(H_IS, 792, 160, 840, 222);
    }

    private void drawNav(Canvas c, NavSession ns, RoutePlan plan) {
        RoutePlan.Man m = ns.nextMan();
        double dist = ns.distToNext();
        boolean arrived = ns.arrived;
        String big = arrived ? Lang.t("Vardınız", "Arrived") : RoutePlan.distShort(dist);
        String rt = radarText();
        if (rt != null && !arrived) {
            // radar anı: manevra kartı geçici olarak büyük radar uyarısına yer verir; manevra tek satırda kalır
            text(c, "Radar", 640, 120, 96, thin, Ufuk.RED, Paint.Align.CENTER);
            text(c, rt.substring(5).trim(), 640, 166, 26, light, Ufuk.RED, Paint.Align.CENTER);
            String man = m == null ? big : big + "  ·  " + (m.road != null && !m.road.isEmpty() ? lower(m.verb()) + "  ·  " + m.road : m.verb());
            text(c, ellipsize(man, 640, 20, med), 640, 204, 20, med, pal.dim, Paint.Align.CENTER);
        } else {
        // okunaklılık: kalın rakam ve yazılar (ince yazı güneşte ve sarsıntıda zor okunuyordu)
        float bw = tw(big, 88, med);
        if (m != null && !arrived && a.map != null) a.map.drawManeuver(c, m, 640 - bw / 2 - 74, 88, 96, pal.warm);
        text(c, big, 640, 118, 88, med, pal.txt, Paint.Align.CENTER);
        String sub = arrived ? plan.destName : (m == null ? "" : (m.road != null && !m.road.isEmpty() ? lower(m.verb()) + "  ·  " + m.road : m.verb()));
        text(c, ellipsize(sub, 680, 28, med), 640, 168, 28, med, Ufuk.mix(pal.txt, pal.dim, 0.25f), Paint.Align.CENTER);
        }
        // sağ: varış
        double remS = ns.remainingS(), remM = ns.remainingM();
        now.setTime(System.currentTimeMillis() + (long) (remS * 1000));
        text(c, eta.format(now), 1150, 108, 56, med, pal.txt, Paint.Align.RIGHT);
        text(c, Lang.t("VARIŞ", "ARRIVAL"), 1150, 60, 13, med, pal.dim, Paint.Align.RIGHT);
        String dur = RoutePlan.durShort(remS);
        text(c, dur + "  ·  " + RoutePlan.distShort(remM), 1150, 144, 22, med, Ufuk.mix(pal.txt, pal.dim, 0.25f), Paint.Align.RIGHT);
        if (plan.destName != null && !plan.destName.trim().isEmpty())
            text(c, ellipsize(plan.destName.trim(), 300, 18, med), 1150, 176, 18, med, pal.dim, Paint.Align.RIGHT);
        // rotayı bitir
        boolean ps = downId == H_STOP;
        // ufuk virajla kıvrılınca çizgiye değmesin diye biraz yukarıda
        ring(c, 1236, 206, 18, Ufuk.RED, ps);
        stroke(Ufuk.RED, 2);
        c.drawLine(1229, 199, 1243, 213, p);
        c.drawLine(1243, 199, 1229, 213, p);
        p.setStyle(Paint.Style.FILL);
        text(c, Lang.t("rotayı bitir", "end route"), 1208, 212, 14, med, pal.dim, Paint.Align.RIGHT);
        hit(H_STOP, 1120, 182, 1262, 232);
    }

    private final Path tri = new Path();
    private Shader npShader;
    private int npKey;

    /** Radyo mu çalıyor (yoksa Bluetooth müzik). */
    private boolean radioActive() {
        if (RadioService.playing || RadioService.loading) return true;
        boolean bt = a.music != null && a.music.uPlaying();
        if (bt) return false;
        String src = a.prefs != null ? a.prefs.getString("np_src", null) : null;    // sürücünün son seçimi
        if (src != null) return "radio".equals(src);
        return !RadioService.curUrl.isEmpty();     // son seçilen radyo (duraklatılmış)
    }

    /** Kaynak seçimi: radyo → ilk favori istasyon çalar (BT durur); müzik → radyo durur, BT çalar. */
    private void pickSource(boolean radio) {
        if (a.prefs != null) a.prefs.edit().putString("np_src", radio ? "radio" : "music").apply();
        if (radio) {
            if (a.music != null && a.music.uPlaying()) musicKey(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE);
            try {
                org.json.JSONArray arr = new org.json.JSONArray(a.getSharedPreferences("rx_radio",
                        android.content.Context.MODE_PRIVATE).getString("favs", "[]"));
                if (arr.length() > 0) {
                    org.json.JSONObject o = arr.getJSONObject(0);
                    RadioService.play(a, o.getString("name"), o.optString("sub", ""), o.getString("url"));
                } else {
                    UfukToast.makeText(a, Lang.t("Favori istasyon yok · listeden seç", "No favourite station"), android.widget.Toast.LENGTH_SHORT).show();
                    a.startActivity(new Intent(a, RadioActivity.class));
                }
            } catch (Throwable t) {
                RxLog.w(t);
            }
        } else {
            if (RadioService.playing || RadioService.loading) RadioService.stop(a);
            if (a.music != null && spotifyInstalled()) {
                // ünitedeki Spotify (indirilen müzik): ekranı açmadan arka planda çalar
                a.music.prefer(HomeOverlays.SPOTIFY);
                a.music.spotifyKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY);
            } else {
                a.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY);
            }
        }
        invalidate();
    }

    private Boolean spotifyInst;

    private boolean spotifyInstalled() {
        if (spotifyInst == null) {
            try {
                a.getPackageManager().getPackageInfo(HomeOverlays.SPOTIFY, 0);
                spotifyInst = true;
            } catch (Throwable t) {
                spotifyInst = false;
            }
        }
        return spotifyInst;
    }

    /** Müzik tuşları: Spotify seçiliyse ona, değilse Bluetooth/etkin oynatıcıya. */
    private void musicKey(int code) {
        if (a.music != null && a.music.prefersSpotify()) a.music.spotifyKey(code);
        else a.mediaKey(code);
    }

    /** Kaynak düğmesi: küçük simge + yazı; seçili olan dolu. */
    private float srcChip(Canvas c, float x, float cy, boolean music, boolean on, boolean playing) {
        String label = music ? Lang.t("MÜZİK", "MUSIC") : Lang.t("RADYO", "RADIO");
        float w = 34 + tw(label, 13, med) + 14, h = 34;
        tmp.set(x, cy - h / 2, x + w, cy + h / 2);
        boolean pr = downId == (music ? H_SRC_MUSIC : H_SRC_RADIO);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ufuk.alpha(pal.acc, pr ? 0x50 : on ? 0x30 : 0x0C));
        c.drawRoundRect(tmp, h / 2, h / 2, p);
        stroke(on ? pal.acc : Ufuk.alpha(pal.dim, 0x70), on ? 1.6f : 1.2f);
        c.drawRoundRect(tmp, h / 2, h / 2, p);
        int col = on ? pal.txt : pal.dim;
        float ix = x + 19;
        if (music) {                                   // nota
            p.setStyle(Paint.Style.FILL);
            p.setColor(col);
            c.drawOval(ix - 7, cy + 2, ix + 1, cy + 8, p);
            stroke(col, 2);
            c.drawLine(ix, cy + 5, ix, cy - 9, p);
            c.drawLine(ix, cy - 9, ix + 6, cy - 6, p);
        } else {                                       // yayın dalgaları
            p.setStyle(Paint.Style.FILL);
            p.setColor(col);
            c.drawCircle(ix, cy + 1, 2.6f, p);
            stroke(col, 1.8f);
            c.drawArc(ix - 7, cy - 6, ix + 7, cy + 8, -140, 100, false, p);
            c.drawArc(ix - 12, cy - 11, ix + 12, cy + 13, -140, 100, false, p);
        }
        p.setStyle(Paint.Style.FILL);
        text(c, label, x + 34, cy + 5, 13, med, on ? pal.acc : pal.dim, Paint.Align.LEFT);
        if (on && playing) {      // küçük canlı çubuklar
            long t = System.currentTimeMillis();
            p.setColor(pal.acc);
            float bx = x + w + 10;
            for (int k = 0; k < 3; k++) {
                float hh = 4 + 8 * (float) Math.abs(Math.sin(t / 220.0 + k * 1.3));
                c.drawRect(bx + k * 6, cy + 6 - hh, bx + 4 + k * 6, cy + 6, p);
            }
        }
        hit(music ? H_SRC_MUSIC : H_SRC_RADIO, x - 4, cy - 26, x + w + 4, cy + 26);
        return x + w;
    }

    private final RectF tmp = new RectF();

    /**
     * Çalan (sürücü tarafı, solda): kaynak, ad, sanatçı / yayın; altında önceki · oynat/duraklat · sonraki.
     * Haritanın üstünde okunması için soldan sağa eriyen zemin rengi.
     */
    private void drawNowPlaying(Canvas c) {
        boolean radio = radioActive();
        MusicCard mc = a.music;
        String title, sub, src;
        boolean playing;
        if (radio) {
            src = Lang.t("RADYO", "RADIO");
            title = RadioService.curName.isEmpty() ? "Radyo" : RadioService.curName;
            sub = RadioService.loading ? "Bağlanıyor…" : RadioService.curSub;
            playing = RadioService.playing;
        } else {
            src = "BLUETOOTH";
            title = mc != null && mc.uTitle() != null && !mc.uTitle().isEmpty() ? mc.uTitle() : "Müzik";
            sub = mc != null && mc.uArtist() != null ? mc.uArtist() : "";
            playing = mc != null && mc.uPlaying();
        }
        int g = pal.ground;
        if (npShader == null || npKey != g) {
            npKey = g;
            npShader = new LinearGradient(0, 0, 460, 0, new int[]{Ufuk.alpha(g, 0xE6), Ufuk.alpha(g, 0xB0), Ufuk.alpha(g, 0)}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP);
        }
        p.setShader(npShader);
        c.drawRect(0, 300, 460, 560, p);
        p.setShader(null);
        // kaynak seçimi: MÜZİK | RADYO
        float x2 = srcChip(c, 40, 324, true, !radio, playing && !radio);
        srcChip(c, x2 + (!radio && playing ? 40 : 10), 324, false, radio, playing && radio);
        text(c, ellipsize(title, 360, 26, med), 48, 376, 26, med, pal.txt, Paint.Align.LEFT);
        if (sub != null && !sub.isEmpty()) text(c, ellipsize(sub, 360, 16, light), 48, 402, 16, light, pal.dim, Paint.Align.LEFT);
        hit(H_NP, 36, 350, 420, 414);
        // düğmeler
        float y = 460;
        float[] xs = {74, 154, 234};
        int[] ids = {H_PREV, H_PLAY, H_NEXT};
        for (int i = 0; i < 3; i++) {
            float x = xs[i], rr = i == 1 ? 30 : 24;
            boolean pr = downId == ids[i];
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ufuk.alpha(pal.acc, pr ? 0x50 : i == 1 ? 0x26 : 0x10));
            c.drawCircle(x, y, rr, p);
            stroke(i == 1 ? pal.acc : Ufuk.alpha(pal.acc, 0x90), 1.6f);
            c.drawCircle(x, y, rr, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(pal.txt);
            if (i == 1) {
                if (playing) {
                    c.drawRect(x - 8, y - 11, x - 3, y + 11, p);
                    c.drawRect(x + 3, y - 11, x + 8, y + 11, p);
                } else {
                    tri.rewind();
                    tri.moveTo(x - 6, y - 12);
                    tri.lineTo(x + 11, y);
                    tri.lineTo(x - 6, y + 12);
                    tri.close();
                    c.drawPath(tri, p);
                }
            } else {
                float sg = i == 0 ? -1 : 1;
                for (int k = 0; k < 2; k++) {
                    float o = sg * (k * 9 - 4.5f);
                    tri.rewind();
                    tri.moveTo(x + o + sg * 7, y);
                    tri.lineTo(x + o - sg * 4, y - 8);
                    tri.lineTo(x + o - sg * 4, y + 8);
                    tri.close();
                    c.drawPath(tri, p);
                }
            }
            hit(ids[i], x - 38, y - 38, x + 38, y + 38);
        }
    }

    /** Radyoda önceki/sonraki: favori istasyonlar arasında dolaşır. */
    private void radioStep(int dir) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray(a.getSharedPreferences("rx_radio", android.content.Context.MODE_PRIVATE).getString("favs", "[]"));
            if (arr.length() == 0) {
                UfukToast.makeText(a, "Favori istasyon yok", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            int cur = -1;
            for (int i = 0; i < arr.length(); i++) if (arr.getJSONObject(i).getString("url").equals(RadioService.curUrl)) cur = i;
            int n = ((cur < 0 ? (dir > 0 ? -1 : 0) : cur) + dir + arr.length()) % arr.length();
            org.json.JSONObject o = arr.getJSONObject(n);
            RadioService.play(a, o.getString("name"), o.optString("sub", ""), o.getString("url"));
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    private void drawMapRings(Canvas c) {
        int col = pal.dark ? pal.faint : pal.dim;
        // rota sırasında: sesli yönlendirme aç / kapat (hoparlör; kapalıyken üstü çizili)
        if (a.navCtl != null && a.navCtl.session != null && !a.navCtl.session.arrived) {
            boolean on = VoiceController.navVoiceOn(getContext());
            float y = 316;
            ring(c, 1236, y, 26, on ? col : Ufuk.RED, downId == H_NAVSES);
            p.setStyle(Paint.Style.FILL);
            p.setColor(on ? pal.txt : Ufuk.RED);
            tri.rewind();
            tri.moveTo(1224, y - 5);
            tri.lineTo(1230, y - 5);
            tri.lineTo(1238, y - 12);
            tri.lineTo(1238, y + 12);
            tri.lineTo(1230, y + 5);
            tri.lineTo(1224, y + 5);
            tri.close();
            c.drawPath(tri, p);
            stroke(on ? pal.txt : Ufuk.RED, 2);
            if (on) {
                c.drawArc(1236, y - 7, 1248, y + 7, -50, 100, false, p);
                c.drawArc(1238, y - 12, 1254, y + 12, -50, 100, false, p);
            } else {
                c.drawLine(1222, y - 13, 1252, y + 13, p);
            }
            p.setStyle(Paint.Style.FILL);
            hit(H_NAVSES, 1200, y - 30, 1272, y + 30);
        }
        int[] ids = {H_PLUS, H_MINUS, H_LOC};
        for (int i = 0; i < 3; i++) {
            float y = 380 + i * 60;
            ring(c, 1236, y, 26, col, downId == ids[i]);
            stroke(pal.txt, 2);
            if (i == 0) {
                c.drawLine(1228, y, 1244, y, p);
                c.drawLine(1236, y - 8, 1236, y + 8, p);
            } else if (i == 1) {
                c.drawLine(1228, y, 1244, y, p);
            } else {
                c.drawCircle(1236, y, 8, p);
                c.drawLine(1236, y - 13, 1236, y - 9, p);
                c.drawLine(1236, y + 9, 1236, y + 13, p);
                c.drawLine(1223, y, 1227, y, p);
                c.drawLine(1245, y, 1249, y, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(1236, y, 2, p);
            }
            p.setStyle(Paint.Style.FILL);
            hit(ids[i], 1200, y - 30, 1272, y + 30);
        }
    }

    private void drawStrip(Canvas c) {
        Climate.State st = a.climate != null ? a.climate.last : null;
        boolean on = st != null && st.valid && st.power;
        text(c, Lang.t("KAPAT", "OFF"), 48, 616, 15, med, Ufuk.RED, Paint.Align.LEFT);
        hit(H_POWER, 36, 596, 130, 628);
        String tl = st != null && st.valid ? ClimateArt.tempText(ClimateArt.tempOf(st.tempL)) : "--";
        String tr = st != null && st.valid ? ClimateArt.tempText(ClimateArt.tempOf(st.tempR)) : "--";
        text(c, tl, 48, 684, 54, thin, on ? pal.cool : pal.faint, Paint.Align.LEFT);
        hit(H_TL, 36, 630, 260, 704);
        text(c, tr, 1232, 684, 54, thin, on ? pal.warm : pal.faint, Paint.Align.RIGHT);
        hit(H_TR, 1020, 630, 1244, 704);
        int fan = st != null ? Math.max(0, Math.min(Climate.FAN_MAX, st.fan)) : 0;
        for (int i = 0; i < Climate.FAN_MAX; i++) {
            p.setColor(on && i < fan ? pal.acc : pal.line);
            r.set(720 + i * 30, 676, 740 + i * 30, 680);
            c.drawRoundRect(r, 2, 2, p);
        }
        hit(H_FAN, 710, 650, 870, 704);
        boolean auto = st != null && st.auto;
        text(c, "AUTO", 884, 684, 16, med, auto ? pal.acc : pal.dim, Paint.Align.LEFT);
        hit(H_AUTO, 874, 650, 950, 704);
        boolean ac = st != null && st.ac;
        text(c, "A/C", 958, 684, 16, ac ? med : reg, ac ? pal.txt : pal.dim, Paint.Align.LEFT);
        hit(H_AC, 950, 650, 1006, 704);
        if (st != null && st.valid && st.recirc) text(c, Lang.t("iç hava", "recirc"), 884, 656, 12, med, pal.warm, Paint.Align.LEFT);
        // menü noktaları ve mikrofon
        // MENÜ: alt ortada belirgin halka (içinde 2×2 kare); menü açıkken ✕
        boolean menuOpen = page != PAGE_HOME;
        boolean pm = downId == H_MENU || downId == H_CLOSE;
        p.setStyle(Paint.Style.FILL);
        p.setColor(pm ? Ufuk.alpha(pal.acc, 0x40) : Ufuk.alpha(pal.acc, menuOpen ? 0x30 : 0x18));
        c.drawCircle(640, 664, 32, p);
        stroke(pal.acc, 1.6f);
        c.drawCircle(640, 664, 32, p);
        if (menuOpen) {
            c.drawLine(630, 654, 650, 674, p);
            c.drawLine(650, 654, 630, 674, p);
        } else {
            for (int k = 0; k < 4; k++) {
                float xx = 629 + (k % 2) * 14, yy = 653 + (k / 2) * 14;
                r.set(xx, yy, xx + 9, yy + 9);
                c.drawRoundRect(r, 2, 2, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
        text(c, menuOpen ? Lang.t("kapat", "close") : Lang.t("MENÜ", "MENU"), 640, 618, 12, med, pal.acc, Paint.Align.CENTER);
        hit(menuOpen ? H_CLOSE : H_MENU, 590, 600, 690, 704);
        micIcon(c, 1040, 672, downId == H_MIC ? pal.acc : pal.dim);
        hit(H_MIC, 1012, 640, 1068, 704);
        p.setColor(pal.line);
        c.drawRect(40, 711, 1240, 713, p);
    }

    // ------------------------------------------------------------ menü
    private static final String[] M1 = {"Benzin", "Park", "Gösterge", "Müzik", "Radyo", "Klima"};
    private static final String[] M2 = {"Uygulamalar", "Yolculuk", "Adreslerim", "Performans"};

    private void drawMenu(Canvas c) {
        text(c, "Ne yapalım?", 640, 70, 22, light, pal.dim, Paint.Align.CENTER);
        for (int i = 0; i < M1.length; i++) {
            float x = 140 + i * 200, y = 180;
            boolean pr = downId == H_ITEM + i;
            menuIcon(c, i, x, y - 62, pr ? pal.acc : pal.txt);
            text(c, M1[i], x, y, 30, light, pr ? pal.acc : pal.txt, Paint.Align.CENTER);
            hit(H_ITEM + i, x - 95, y - 100, x + 95, y + 30);
        }
        for (int i = 0; i < M2.length; i++) {
            float x = 340 + i * 200, y = 360;
            boolean pr = downId == H_ITEM + 10 + i;
            menuIcon(c, 10 + i, x, y - 40, pr ? pal.acc : pal.dim);
            text(c, M2[i], x, y, 22, light, pr ? pal.acc : pal.txt, Paint.Align.CENTER);
            hit(H_ITEM + 10 + i, x - 95, y - 70, x + 95, y + 20);
        }
    }

    private void openItem(int i) {
        Class<?> k = null;
        switch (i) {
            case 0: k = FuelActivity.class; break;
            case 1: k = ParkActivity.class; break;
            case 2: a.openSpeed(); break;
            case 3: k = MusicActivity.class; break;
            case 4: k = RadioActivity.class; break;
            case 5: k = ClimateActivity.class; break;
            case 10: k = AppsActivity.class; break;
            case 11: k = TripActivity.class; break;
            case 12: k = MyAddressActivity.class; break;
            case 13: k = PerfActivity.class; break;
        }
        setPage(PAGE_HOME);
        if (k != null) {
            try {
                a.startActivity(new Intent(a, k));
            } catch (Throwable t) {
                RxLog.w(t);
            }
        }
    }

    // ------------------------------------------------------------ palet seçici
    private void drawPalette(Canvas c) {
        text(c, "Görünüm", 640, 80, 40, thin, pal.txt, Paint.Align.CENTER);
        text(c, "renk değişikliği anında uygulanır", 640, 112, 15, light, pal.dim, Paint.Align.CENTER);
        String[] mn = {"Otomatik", "Gündüz", "Gece"};
        int cur = Ufuk.mode(getContext());
        for (int i = 0; i < 3; i++) {
            float x = 440 + i * 200;
            boolean sel = cur == i;
            modeIcon(c, x - 52, 186, i, sel ? pal.txt : pal.dim);
            text(c, mn[i], x - 28, 194, 24, sel ? med : light, sel ? pal.txt : pal.dim, Paint.Align.LEFT);
            if (sel) {
                p.setColor(pal.acc);
                c.drawRect(x - 70, 207, x + 92, 209, p);
            }
            hit(H_PMODE + i, x - 80, 160, x + 100, 220);
        }
        text(c, "Otomatik: güneş doğunca gündüz, batınca gece rengi", 640, 236, 14, light, pal.dim, Paint.Align.CENTER);
        text(c, "GÜNDÜZ", 120, 318, 14, med, pal.dim, Paint.Align.LEFT);
        int di = Ufuk.dayIndex(getContext());
        for (int i = 0; i < Ufuk.DAY.length; i++) {
            float x = 300 + i * 170;
            chip(c, x, 330, Ufuk.DAY[i], di == i);
            text(c, Ufuk.DAY[i].name, x, 390, 17, di == i ? med : light, di == i ? pal.txt : pal.dim, Paint.Align.CENTER);
            hit(H_PDAY + i, x - 60, 280, x + 60, 400);
        }
        text(c, "GECE", 120, 468, 14, med, pal.dim, Paint.Align.LEFT);
        chip(c, 300, 480, Ufuk.NIGHT, pal.dark);
        text(c, "Gece", 300, 540, 17, med, pal.txt, Paint.Align.CENTER);
        hit(H_PNIGHT, 240, 430, 360, 550);
        text(c, "“renk kum” · “gece modu” · “gündüz modu” sesli de değişir", 640, 590, 14, light, pal.faint, Paint.Align.CENTER);
    }

    private void chip(Canvas c, float x, float y, Ufuk.Pal pp, boolean sel) {
        p.setShader(new LinearGradient(0, y - 34, 0, y + 34, pp.skyTop, pp.ground, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, 34, p);
        p.setShader(null);
        c.save();
        path.rewind();
        path.addCircle(x, y, 34, Path.Direction.CW);
        c.clipPath(path);
        stroke(pp.acc, 3);
        c.drawLine(x - 30, y + 8, x + 30, y + 2, p);
        stroke(pp.route, 4);
        c.drawLine(x - 6, y + 30, x + 10, y - 4, p);
        c.restore();
        stroke(pal.line, 1);
        c.drawCircle(x, y, 34, p);
        if (sel) {
            stroke(pal.txt, 2);
            c.drawCircle(x, y, 40, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    // ------------------------------------------------------------ simgeler (ince çizgi)
    private void modeIcon(Canvas c, float x, float y, int mode, int col) {
        if (mode == Ufuk.AUTO) {
            stroke(col, 2);
            c.drawCircle(x, y, 10, p);
            p.setStyle(Paint.Style.FILL);
            r.set(x - 10, y - 10, x + 10, y + 10);
            c.drawArc(r, 90, 180, true, p);
        } else if (mode == Ufuk.DAY_MODE) {
            stroke(col, 2);
            c.drawCircle(x, y, 7, p);
            for (int k = 0; k < 8; k++) {
                double t = Math.toRadians(k * 45);
                c.drawLine(x + (float) (11 * Math.cos(t)), y + (float) (11 * Math.sin(t)), x + (float) (15 * Math.cos(t)), y + (float) (15 * Math.sin(t)), p);
            }
        } else {
            p.setStyle(Paint.Style.FILL);
            p.setColor(col);
            if (moon == null) {
                moon = new Path();
                moon.addCircle(0, 0, 11, Path.Direction.CW);
                Path cut = new Path();
                cut.addCircle(7, -4, 10, Path.Direction.CW);
                moon.op(cut, Path.Op.DIFFERENCE);
            }
            c.save();
            c.translate(x, y);
            c.drawPath(moon, p);
            c.restore();
        }
        p.setStyle(Paint.Style.FILL);
    }

    private Path moon;

    private void searchIcon(Canvas c, float x, float y, int col) {
        stroke(col, 2);
        c.drawCircle(x - 3, y - 3, 8, p);
        c.drawLine(x + 3, y + 3, x + 11, y + 11, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void homeIcon(Canvas c, float x, float y, int col) {
        stroke(col, 2);
        path.rewind();
        path.moveTo(x - 12, y - 1);
        path.lineTo(x, y - 12);
        path.lineTo(x + 12, y - 1);
        c.drawPath(path, p);
        path.rewind();
        path.moveTo(x - 9, y - 3);
        path.lineTo(x - 9, y + 11);
        path.lineTo(x + 9, y + 11);
        path.lineTo(x + 9, y - 3);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void workIcon(Canvas c, float x, float y, int col) {
        stroke(col, 2);
        r.set(x - 12, y - 6, x + 12, y + 11);
        c.drawRoundRect(r, 2, 2, p);
        path.rewind();
        path.moveTo(x - 5, y - 6);
        path.lineTo(x - 5, y - 11);
        path.lineTo(x + 5, y - 11);
        path.lineTo(x + 5, y - 6);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void micIcon(Canvas c, float x, float y, int col) {
        stroke(col, 2);
        r.set(x - 5, y - 13, x + 5, y + 3);
        c.drawRoundRect(r, 5, 5, p);
        r.set(x - 9, y - 7, x + 9, y + 7);
        c.drawArc(r, 0, 180, false, p);
        c.drawLine(x, y + 7, x, y + 12, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void menuIcon(Canvas c, int i, float x, float y, int col) {
        stroke(col, 2);
        switch (i) {
            case 0: // benzin
                r.set(x - 11, y - 13, x + 5, y + 13);
                c.drawRoundRect(r, 2, 2, p);
                c.drawLine(x - 7, y - 6, x + 1, y - 6, p);
                path.rewind();
                path.moveTo(x + 5, y - 6);
                path.lineTo(x + 11, y - 1);
                path.lineTo(x + 11, y + 9);
                c.drawPath(path, p);
                break;
            case 1: // park
                p.setStyle(Paint.Style.FILL);
                text(c, "P", x, y + 10, 28, light, col, Paint.Align.CENTER);
                break;
            case 2: case 13: // gösterge / performans
                r.set(x - 14, y - 14, x + 14, y + 14);
                c.drawArc(r, 150, 240, false, p);
                c.drawLine(x, y, x + 8, y - 7, p);
                break;
            case 3: // müzik
                c.drawCircle(x - 7, y + 7, 4, p);
                c.drawCircle(x + 5, y + 3, 4, p);
                path.rewind();
                path.moveTo(x - 3, y + 7);
                path.lineTo(x - 3, y - 12);
                path.lineTo(x + 9, y - 15);
                path.lineTo(x + 9, y + 3);
                c.drawPath(path, p);
                break;
            case 4: // radyo
                p.setStyle(Paint.Style.FILL);
                p.setColor(col);
                c.drawCircle(x, y, 3, p);
                stroke(col, 2);
                for (int k = 9; k <= 15; k += 6) {
                    r.set(x - k, y - k, x + k, y + k);
                    c.drawArc(r, -40, 80, false, p);
                    c.drawArc(r, 140, 80, false, p);
                }
                break;
            case 5: // klima (kar tanesi)
                for (int k = 0; k < 3; k++) {
                    double t = Math.toRadians(k * 60);
                    float dx = (float) (12 * Math.cos(t)), dy = (float) (12 * Math.sin(t));
                    c.drawLine(x - dx, y - dy, x + dx, y + dy, p);
                }
                break;
            case 10: // uygulamalar
                for (int k = 0; k < 4; k++) {
                    float xx = x - 10 + (k % 2) * 12, yy = y - 10 + (k / 2) * 12;
                    r.set(xx, yy, xx + 8, yy + 8);
                    c.drawRect(r, p);
                }
                break;
            case 11: // yolculuk
                c.drawLine(x - 12, y + 10, x - 4, y - 10, p);
                c.drawLine(x + 12, y + 10, x + 4, y - 10, p);
                c.drawLine(x, y + 8, x, y + 3, p);
                c.drawLine(x, y - 2, x, y - 6, p);
                break;
            case 12: // adreslerim
                homeIcon(c, x, y, col);
                break;
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static String lower(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toLowerCase(new Locale("tr", "TR")) + s.substring(1);
    }

    private String ellipsize(String s, float max, float size, Typeface tf) {
        if (s == null) return "";
        if (tw(s, size, tf) <= max) return s;
        int n = p.breakText(s, true, Math.max(0, max - p.measureText("…")), null);
        return s.substring(0, Math.max(1, n)).trim() + "…";
    }

    // ------------------------------------------------------------ dokunma
    private int find(float x, float y) {
        float lx = x / u, ly = y / u;
        for (int i = hits - 1; i >= 0; i--) if (hitR[i].contains(lx, ly)) return hitId[i];
        return -1;
    }

    private final Runnable longPress = new Runnable() {
        @Override
        public void run() {
            if (downId == H_MODE) {
                downId = -1;
                setPage(PAGE_PALETTE);
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            }
        }
    };

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downId = find(e.getX(), e.getY());
                downAt = System.currentTimeMillis();
                if (downId < 0 && page != PAGE_HOME && e.getY() < getHeight() - 120 * u) {
                    setPage(PAGE_HOME);              // menüde boş yere dokununca kapanır
                    return true;
                }
                if (downId < 0) return false;        // haritaya geçsin
                if (downId == H_MODE) postDelayed(longPress, 550);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longPress);
                int id = downId;
                downId = -1;
                if (id >= 0 && find(e.getX(), e.getY()) == id) act(id);
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress);
                downId = -1;
                invalidate();
                return true;
        }
        return true;
    }

    private void send(int cmd) {
        if (a.climate == null || !a.climate.send(cmd, 0))
            UfukToast.makeText(a, "Komut gitmedi", android.widget.Toast.LENGTH_SHORT).show();
    }

    private void act(int id) {
        if (id >= H_PNIGHT) {
            Ufuk.setMode(getContext(), Ufuk.NIGHT_MODE);
            invalidate();
            return;
        }
        if (id >= H_PDAY) {
            Ufuk.setDay(getContext(), id - H_PDAY);
            if (Ufuk.mode(getContext()) == Ufuk.NIGHT_MODE) Ufuk.setMode(getContext(), Ufuk.DAY_MODE);
            invalidate();
            return;
        }
        if (id >= H_PMODE) {
            Ufuk.setMode(getContext(), id - H_PMODE);
            invalidate();
            return;
        }
        if (id >= H_ITEM) {
            openItem(id - H_ITEM);
            return;
        }
        Climate.State st = a.climate != null ? a.climate.last : null;
        switch (id) {
            case H_NEREYE:
                a.startActivity(new Intent(a, NereyeActivity.class));
                break;
            case H_EV:
                a.nav.goTo("ev");
                break;
            case H_IS:
                a.nav.goTo("is");
                break;
            case H_MUSIC:
                a.startActivity(new Intent(a, MusicActivity.class));
                break;
            case H_SRC_MUSIC:
                pickSource(false);
                break;
            case H_SRC_RADIO:
                pickSource(true);
                break;
            case H_NP:
                a.startActivity(new Intent(a, radioActive() ? RadioActivity.class : MusicActivity.class));
                break;
            case H_PLAY:
                if (radioActive()) RadioService.toggle(a);
                else musicKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                break;
            case H_PREV:
                if (radioActive()) radioStep(-1);
                else musicKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                break;
            case H_NEXT:
                if (radioActive()) radioStep(1);
                else musicKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT);
                break;
            case H_MODE:
                Ufuk.cycleMode(getContext());
                String[] n = {"Otomatik renk", "Gündüz", "Gece"};
                UfukToast.makeText(a, n[Ufuk.mode(getContext())] + " · basılı tut: renk paleti", android.widget.Toast.LENGTH_SHORT).show();
                break;
            case H_RADAR: {
                Drive dr = Drive.get(getContext());
                dr.setRadar(!dr.radarOn());
                break;
            }
            case H_SPEED:
                a.openSpeed();
                break;
            case H_STOP:
                if (a.navCtl != null) a.navCtl.stop();
                break;
            case H_PLUS:
                if (a.map != null) a.map.zoomStep(1f);
                break;
            case H_MINUS:
                if (a.map != null) a.map.zoomStep(-1f);
                break;
            case H_LOC:
                if (a.map != null) a.map.recenter();
                break;
            case H_NAVSES: {
                boolean on = !VoiceController.navVoiceOn(getContext());
                VoiceController.setNavVoice(getContext(), on);
                note(Lang.t("YÖNLENDİRME", "GUIDANCE"), on ? Lang.t("Sesli yönlendirme açık", "Voice guidance on")
                        : Lang.t("Sesli yönlendirme kapalı", "Voice guidance off"), 2500);
                break;
            }
            case H_POWER:
                if (st != null && st.power) send(Climate.POWER);
                else if (a.ctl != null) a.ctl.powerOnFan2();
                break;
            case H_TL:
            case H_TR:
            case H_FAN:
                a.startActivity(new Intent(a, ClimateActivity.class));
                break;
            case H_AUTO:
                send(Climate.AUTO);
                break;
            case H_AC:
                send(Climate.AC);
                break;
            case H_MENU:
                setPage(PAGE_MENU);
                break;
            case H_CLOSE:
                setPage(PAGE_HOME);
                break;
            case H_MIC:
                a.voice.listen();
                break;
        }
    }
}
