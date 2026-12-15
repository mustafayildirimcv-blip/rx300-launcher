package tr.rx300.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

/** Ana ekranda sağdan sola kaydırınca açılan hız sayfası (segmentli halka tasarımı). */
public class SpeedActivity extends Activity implements Drive.Listener {

    static SpeedActivity current;
    private Gauge g;
    private boolean asked;

    void pickRoads() {
        UfukToast.makeText(this, "roads.bin dosyasını seç (Download klasöründe)", Toast.LENGTH_LONG).show();
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, 55);
        } catch (Throwable t) {
            UfukToast.makeText(this, "Dosya seçici açılamadı", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, final android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 55 || res != RESULT_OK || data == null || data.getData() == null) return;
        UfukToast.makeText(this, "Yol dosyası kopyalanıyor…", Toast.LENGTH_SHORT).show();
        Bg.run(new Runnable() {
            @Override
            public void run() {
                final boolean ok = Drive.get(SpeedActivity.this).importRoads(data.getData());
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        UfukToast.makeText(SpeedActivity.this, ok ? "Yol dosyası yüklendi" : "Bu dosya roads.bin değil", Toast.LENGTH_LONG).show();
                        if (!ok) asked = false;
                    }
                });
            }
        });
    }
    private final Handler h = new Handler();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.apply(this);   // ekran boyutuna göre ölçek (tasarım 1280×720)
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);
        g = new Gauge(this);
        if (Ufuk.enabled(this)) {
            Ufuk.Pal pl = Ufuk.pal(this);
            getWindow().setStatusBarColor(pl.skyTop);
            getWindow().setNavigationBarColor(pl.dark ? pl.ground : pl.skyBot);
            setContentView(g);
        } else setContentView(LeftBar.wrap(this, g, -1));
    }

    @Override
    protected void onResume() {
        super.onResume();
        current = this;
        Drive.get(this).add(this);
        Drive.askLocation(this);
        if (Drive.get(this).noPermission) g.update(Drive.get(this));
        h.post(blink);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (current == this) current = null;
        Drive.get(this).remove(this);
        h.removeCallbacks(blink);
    }

    @Override
    public void onDrive(Drive d) {
        g.update(d);
    }

    private final Runnable blink = new Runnable() {
        @Override
        public void run() {
            g.blink = !g.blink;
            if (g.over()) g.invalidate();
            h.postDelayed(this, 500);
        }
    };

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    // ------------------------------------------------------------------ gösterge
    final class Gauge extends View {
        static final int MAX = 200;
        static final float START = 150f, SWEEP = 240f;

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        {
            UfukFont.tnum(p);
        }
        private final Typeface light = UfukFont.light();
        private final Typeface med = UfukFont.med();

        float shown = 0, target = 0;
        private float lastTarget, decel;
        private long lastT, brakeUntil;

        boolean braking() {
            return android.os.SystemClock.uptimeMillis() < brakeUntil;
        }
        boolean hasFix;
        int limit = -1;
        boolean est, cond;
        String road = "", top = "";
        int topColor = Ui.DIM;
        String avg = "--", max = "--", dur = "--", dist = "--";
        boolean blink;
        private float downX, downY;

        Gauge(Context c) {
            super(c);
            setBackgroundColor(0xFF000000);
            top = "GPS aranıyor…";
            setOnLongClickListener(new OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    if (Math.abs(downX - getWidth() / 2f) > getWidth() * 0.3f) {
                        Drive.get(getContext()).resetTrip();
                        UfukToast.makeText(getContext(), "Yolculuk sıfırlandı", Toast.LENGTH_SHORT).show();
                        avg = max = dur = dist = "--";
                        invalidate();
                    }
                    return true;
                }
            });
        }

        private final boolean ufuk = Ufuk.enabled(getContext());
        private final UfukArt ua = new UfukArt();
        private final android.graphics.RectF arcR = new android.graphics.RectF();

        /** Ufuk tasarımı: ortada dev hız ve ince yay, zeminde akan şerit çizgileri, solda sınır, sağda yolculuk. */
        private void drawUfuk(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0) return;
            float diff = target - shown;
            if (Math.abs(diff) > 0.2f) {
                shown += diff * 0.22f;
                postInvalidateOnAnimation();
            } else shown = target;
            float u = Math.min(w / 1280f, h / 720f), gx = (w - 1280 * u) / 2f, gy = (h - 720 * u) / 2f, hz = gy + 360 * u;
            boolean ov = over();
            ua.prepare(getContext(), w, h, hz, ov ? 0xFFEF4444 : 0);
            Ufuk.Pal pl = ua.pal;
            ua.sky(c, w, h, hz);
            ua.grid(c, w, h, hz, pl.acc);
            // şerit çizgileri: kenarlar ufukta birleşir, orta kesik çizgi hızla akar
            int lane = pl.dark ? 0xCCFFFFFF : 0xCC1E293B;
            ua.stroke(lane, 4 * u);
            c.drawLine(gx + 610 * u, hz, gx + 310 * u, h, ua.p);
            c.drawLine(gx + 670 * u, hz, gx + 970 * u, h, ua.p);
            float phase = (android.os.SystemClock.uptimeMillis() % 100000) / 1000f * Math.max(0, shown) / 40f;
            for (int k = 0; k < 7; k++) {
                float t = ((k + phase) % 7) / 7f;
                float y0 = hz + (h - hz) * t * t, y1 = hz + (h - hz) * Math.min(1, (t + 0.05f) * (t + 0.05f));
                ua.stroke(Ufuk.alpha(lane, (int) (60 + 180 * t)), (1.5f + 3f * t) * u);
                c.drawLine(w / 2f, y0, w / 2f, y1, ua.p);
            }
            if (shown > 1) postInvalidateDelayed(33);
            ua.bottomFade(c, w, h, 165 * u);
            c.save();
            c.translate(gx, gy);
            drawCar(c, u, pl, braking());
            // yay ve hız (Konsept A çift katmanlı parlayan yay + uç nokta)
            arcR.set(340 * u, 40 * u, 940 * u, 640 * u);
            ua.stroke(Ufuk.alpha(pl.line, 0xCC), 2.5f * u);
            c.drawArc(arcR, 200, 140, false, ua.p);
            float k = Math.max(0, Math.min(1, shown / MAX));
            int arcCol = ov ? Ufuk.RED : pl.acc;
            if (k > 0.002f) {
                ua.stroke(Ufuk.alpha(arcCol, 0x38), 14 * u);
                c.drawArc(arcR, 200, 140 * k, false, ua.p);
                ua.stroke(arcCol, 5.5f * u);
                c.drawArc(arcR, 200, 140 * k, false, ua.p);
                double ang = Math.toRadians(200 + 140 * k);
                float tipX = (float) (640 * u + Math.cos(ang) * 300 * u);
                float tipY = (float) (340 * u + Math.sin(ang) * 300 * u);
                ua.p.setStyle(Paint.Style.FILL);
                ua.p.setColor(0xFFFFFFFF);
                c.drawCircle(tipX, tipY, 4.5f * u, ua.p);
            }
            ua.text(c, hasFix ? String.valueOf(Math.round(shown)) : "–", 640 * u, 290 * u, 220 * u, ua.thin, ov && blink ? Ufuk.RED : pl.txt, Paint.Align.CENTER);
            ua.text(c, "km/sa", 640 * u, 330 * u, 20 * u, ua.light, pl.dim, Paint.Align.CENTER);
            // üst bilgi (yön, radar, sonraki sınır)
            if (top != null && !top.isEmpty())
                ua.text(c, ua.fit(top, 560 * u, 18 * u, ua.reg), 640 * u, 52 * u, 18 * u, ua.reg, topColor == Ui.AMBER ? pl.warm : pl.dim, Paint.Align.CENTER);
            // sol: hız sınırı ve yol (ambient glow + architectural dolgu)
            if (limit > 0 && limit < 255) {
                ua.p.setStyle(Paint.Style.FILL);
                ua.p.setColor(pl.dark ? 0x990B121E : 0xCCFFFFFF);
                c.drawCircle(140 * u, 170 * u, 50 * u, ua.p);
                ua.stroke(Ufuk.alpha(Ufuk.RED, 0x38), 14 * u);
                c.drawCircle(140 * u, 170 * u, 50 * u, ua.p);
                ua.stroke(Ufuk.RED, 6 * u);
                c.drawCircle(140 * u, 170 * u, 50 * u, ua.p);
                ua.text(c, String.valueOf(limit) + (est ? "?" : ""), 140 * u, 182 * u, (limit >= 100 ? 34 : 38) * u, ua.med, pl.txt, Paint.Align.CENTER);
            } else if (limit == 255) {
                ua.stroke(pl.dim, 3 * u);
                c.drawCircle(140 * u, 170 * u, 50 * u, ua.p);
                c.drawLine(105 * u, 205 * u, 175 * u, 135 * u, ua.p);
            }
            ua.text(c, ua.fit(road, 260 * u, 20 * u, ua.med), 140 * u, 260 * u, 20 * u, ua.med, pl.acc, Paint.Align.CENTER);
            if (cond) ua.text(c, "saatli sınır", 140 * u, 284 * u, 13 * u, ua.light, pl.dim, Paint.Align.CENTER);
            // sağ: yolculuk (hafif architectural cam şerit)
            arcR.set(1015 * u, 68 * u, 1244 * u, 336 * u);
            ua.p.setStyle(Paint.Style.FILL);
            ua.p.setColor(pl.dark ? 0x880B121E : 0x99FFFFFF);
            c.drawRoundRect(arcR, 18 * u, 18 * u, ua.p);
            ua.stroke(Ufuk.alpha(pl.line, 0xAA), 1.2f * u);
            c.drawRoundRect(arcR, 18 * u, 18 * u, ua.p);
            String[] lab = {"ORTALAMA", "EN YÜKSEK", "SÜRE", "MESAFE"};
            String[] val = {avg, max, dur, dist};
            for (int i = 0; i < 4; i++) {
                float y = 110 * u + i * 60 * u;
                ua.text(c, val[i], 1220 * u, y, 34 * u, ua.thin, pl.txt, Paint.Align.RIGHT);
                ua.text(c, lab[i], 1220 * u, y + 20 * u, 12 * u, ua.med, pl.dim, Paint.Align.RIGHT);
            }
            ua.text(c, "basılı tut (kenarda): yolculuğu sıfırla", 1220 * u, 360 * u, 12 * u, ua.light, pl.faint, Paint.Align.RIGHT);
            ua.back(c, "Gösterge", u);
            c.restore();
        }

        // ---------------------------------------------------------------- yoldaki araç (fotoğraf, şeffaf zemin)
        // res/drawable-nodpi/ufuk_car.webp ve ufuk_car_fren.webp (aynı kadraj, stoplar yanık). Plaka içerdiği için
        // repoda değil (.gitignore); dosyalar yoksa araç çizilmez.
        private android.graphics.Bitmap carBmp, brakeBmp;
        private boolean carTried;
        private float brakeK;
        private final android.graphics.Paint cp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        private final android.graphics.RectF cr = new android.graphics.RectF();

        private android.graphics.Bitmap res(String name) {
            try {
                int id = getResources().getIdentifier(name, "drawable", getContext().getPackageName());
                return id == 0 ? null : android.graphics.BitmapFactory.decodeResource(getResources(), id);
            } catch (Throwable t) {
                RxLog.w(t);
                return null;
            }
        }

        /** Frende stoplar yanar (yumuşak geçiş); gece arka lambalar hafif yanık. */
        private void drawCar(Canvas c, float u, Ufuk.Pal pl, boolean braking) {
            if (!carTried) {
                carTried = true;
                carBmp = res("ufuk_car");
                brakeBmp = res("ufuk_car_fren");
            }
            if (carBmp == null) return;
            float target = braking ? 1f : pl.dark ? 0.35f : 0f;
            brakeK += (target - brakeK) * 0.25f;
            if (Math.abs(target - brakeK) > 0.01f) postInvalidateDelayed(33);
            else brakeK = target;
            float cw = 272 * u, ch = cw * carBmp.getHeight() / carBmp.getWidth();
            float l = 640 * u - cw / 2, b = 716 * u;
            cr.set(l, b - ch, l + cw, b);
            cp.setAlpha(255);
            c.drawBitmap(carBmp, null, cr, cp);
            if (brakeBmp != null && brakeK > 0.01f) {
                cp.setAlpha(Math.round(255 * brakeK));
                c.drawBitmap(brakeBmp, null, cr, cp);
                cp.setAlpha(255);
            }
        }

        boolean over() {
            return limit > 0 && limit < 255 && Math.round(target) > limit + 5;
        }

        void update(Drive d) {
            hasFix = d.loc != null;
            if (d.noPermission) {
                top = "Konum izni yok";
                topColor = Ui.AMBER;
                invalidate();
                return;
            }
            target = (float) d.kmh;
            // fren: hızın düşme oranı (km/h/s), yumuşatılmış; > 3,5 km/h/s ise stoplar yanar, 0,7 sn tutulur
            long now = android.os.SystemClock.uptimeMillis();
            if (lastT != 0) {
                float dt = (now - lastT) / 1000f;
                if (dt > 0.15f) {
                    float rate = (lastTarget - target) / dt;
                    decel = decel * 0.4f + rate * 0.6f;
                    if (decel > 3.5f && target > 3) brakeUntil = now + 700;
                    lastT = now;
                    lastTarget = target;
                }
            } else {
                lastT = now;
                lastTarget = target;
            }
            RoadIndex.Result r = d.road;
            limit = r == null ? -1 : r.limit;
            est = r != null && r.estimated;
            cond = r != null && r.conditional;
            road = r == null ? d.roadStatus : r.label();
            if (d.roadsMissing && !asked) {
                asked = true;
                pickRoads();
            }

            String dir = Drive.compass(d.heading);
            String info = "";
            topColor = Ui.DIM;
            if (r != null) {
                if (r.camDist >= 0) {
                    info = "RADAR " + (int) (Math.round(r.camDist / 10.0) * 10) + " m" + (r.camLimit > 0 && r.camLimit < 255 ? " · " + r.camLimit : "");
                    topColor = Ui.AMBER;
                } else if (r.nextLimit > 0) {
                    info = (int) (Math.round(r.nextDist / 50.0) * 50) + " m → " + (r.nextLimit == 255 ? "sınırsız" : String.valueOf(r.nextLimit));
                    if (r.nextLimit < r.limit || r.limit == 255) topColor = Ui.AMBER;
                } else if (r.tunnel) {
                    info = "TÜNEL";
                } else if (r.conditional) {
                    info = "saatli sınır";
                    topColor = Ui.AMBER;
                }
            }
            top = dir.isEmpty() ? info : (info.isEmpty() ? dir : dir + "  ·  " + info);

            int a = d.avgKmh();
            avg = a < 0 ? "--" : String.valueOf(a);
            max = d.maxKmh < 1 ? "--" : String.valueOf((int) Math.round(d.maxKmh));
            long m = d.tripMs() / 60000;
            dur = m < 60 ? m + " dk" : (m / 60) + " sa " + String.format("%02d", m % 60) + " dk";
            double km = d.tripDist / 1000.0;
            dist = (km < 100 ? String.format("%.1f", km) : String.valueOf(Math.round(km))).replace('.', ',') + " km";
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = e.getX();
                downY = e.getY();
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (ufuk && Math.abs(dx) < 20 && Math.abs(dy) < 20 && e.getX() < getWidth() * 0.2f && e.getY() < getHeight() * 0.12f) {
                    cancelLongPress();
                    finish();
                    return true;
                }
                if (Math.abs(dx) < 20 && Math.abs(dy) < 20 && road.startsWith("yol dosyası")) {
                    pickRoads();
                    return true;
                }
                if (dx > Ui.dp(getContext(), 140) && Math.abs(dy) < Math.abs(dx) * 0.6f) {
                    cancelLongPress();
                    finish();
                    return true;
                }
                if (dx < -Ui.dp(getContext(), 140) && Math.abs(dy) < Math.abs(-dx) * 0.6f) {
                    // üçüncü sayfa: benzin istasyonları
                    cancelLongPress();
                    startActivity(new android.content.Intent(SpeedActivity.this, FuelActivity.class));
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                    return true;
                }
            }
            return super.onTouchEvent(e);
        }

        private float ang(float v) {
            return START + SWEEP * Math.max(0, Math.min(MAX, v)) / MAX;
        }

        // --- Optitron kadranı: ölçek bitmap'e bir kez çizilir, sınır ya da boyut değişince yenilenir
        private android.graphics.Bitmap dial;
        private int dialLimit = -2, dialW, dialH;
        private final android.graphics.Path needle = new android.graphics.Path();
        static final int WHITE = 0xFFEBF5FF, HOT = 0xFFFF5A46, NEEDLE = 0xFFFF7828;

        /** Kadran resminin ekrandaki sol üst köşesi. */
        private float dialX, dialY;

        private void buildDial(int W, int H, float cx, float cy, float R, int lim) {
            // ölçek 150°–390° arası: en alt nokta cy + R·sin30° ; parıltı ve kalın çizgi için pay
            float pad = 24 * R / 300f;
            int bw = (int) Math.ceil(2 * R + 2 * pad), bh = (int) Math.ceil(1.5f * R + 2 * pad);
            if (dial == null || dial.getWidth() != bw || dial.getHeight() != bh) {
                if (dial != null) dial.recycle();
                dial = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888);
            }
            dialX = cx - R - pad;
            dialY = cy - R - pad;
            dial.eraseColor(0);
            Canvas d = new Canvas(dial);
            d.translate(-dialX, -dialY);
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            q.setStrokeCap(Paint.Cap.ROUND);
            float u = R / 300f;
            for (int v = 0; v <= MAX; v += 5) {
                double a = Math.toRadians(ang(v));
                float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                boolean big = v % 20 == 0, mid = v % 10 == 0;
                float r0 = R - (big ? 34 : mid ? 22 : 12) * u;
                int col = lim > 0 && lim < 255 && v > lim ? HOT : WHITE;
                q.setStyle(Paint.Style.STROKE);
                q.setStrokeWidth((big ? 5 : mid ? 3 : 2) * u);
                q.setColor(col);
                q.setShadowLayer(7 * u, 0, 0, (col & 0x00FFFFFF) | 0xAA000000);
                d.drawLine(cx + cos * r0, cy + sin * r0, cx + cos * R, cy + sin * R, q);
                if (big) {
                    q.setStyle(Paint.Style.FILL);
                    q.setTypeface(UfukFont.semi());
                    q.setTextAlign(Paint.Align.CENTER);
                    q.setTextSize(30 * u);
                    float rr = R - 70 * u;
                    d.drawText(num(v), cx + cos * rr, cy + sin * rr + 11 * u, q);
                }
            }
            dialLimit = lim;
            dialW = W;
            dialH = H;
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (dial != null) {
                dial.recycle();
                dial = null;
                dialLimit = -2;
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            if (ufuk) {
                drawUfuk(c);
                return;
            }
            int Wi = getWidth(), Hi = getHeight();
            float W = Wi, H = Hi;
            float cx = W / 2f, cy = H * 0.56f;
            float R = Math.min(H * 0.43f, W * 0.25f);
            float u = R / 300f;

            // değeri yumuşak yaklaştır
            float diff = target - shown;
            if (Math.abs(diff) > 0.2f) {
                shown += diff * 0.22f;
                postInvalidateOnAnimation();
            } else shown = target;

            boolean ov = over();
            int lim = limit > 0 && limit < 255 ? limit : -1;
            if (dial == null || dialLimit != lim || dialW != Wi || dialH != Hi) buildDial(Wi, Hi, cx, cy, R, lim);
            c.drawBitmap(dial, dialX, dialY, null);

            // --- ibre
            double a = Math.toRadians(ang(hasFix ? shown : 0));
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            float pc = -sin, ps = cos;
            needle.reset();
            needle.moveTo(cx + cos * (R - 20 * u), cy + sin * (R - 20 * u));
            needle.lineTo(cx + pc * 8 * u, cy + ps * 8 * u);
            needle.lineTo(cx - cos * 40 * u, cy - sin * 40 * u);
            needle.lineTo(cx - pc * 8 * u, cy - ps * 8 * u);
            needle.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(NEEDLE);
            p.setShadowLayer(10 * u, 0, 0, 0xCCFF7828);
            c.drawPath(needle, p);
            p.clearShadowLayer();
            p.setColor(0xFF121216);
            c.drawCircle(cx, cy, 34 * u, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * u);
            p.setColor(0xFF3C3C46);
            c.drawCircle(cx, cy, 34 * u, p);
            p.setStyle(Paint.Style.FILL);

            // --- dijital hız (göbeğin altında)
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UfukFont.semi());
            p.setTextSize(64 * u);
            p.setColor(ov && blink ? HOT : ov ? 0xFFFF8A80 : WHITE);
            c.drawText(hasFix ? String.valueOf(Math.round(target)) : "--", cx, cy + 142 * u, p);
            p.setTypeface(light);
            p.setTextSize(20 * u);
            p.setColor(0xFF6E82A0);
            c.drawText("km/sa", cx, cy + 172 * u, p);

            // --- sol sütun: levha, yol, yön/uyarı
            float lx = W * 0.11f, colW = W * 0.2f;
            float sr = Math.min(58f, W * 0.045f);
            float sy = H * 0.24f;
            if (limit >= 0) drawSign(c, lx, sy, sr);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(med);
            p.setTextSize(26);
            p.setColor(r0(road) ? Ui.AMBER : 0xFFC8D7EB);
            if (!road.isEmpty()) c.drawText(fitText(road, colW), lx, sy + sr + 46, p);
            p.setTextSize(20);
            p.setColor(topColor == Ui.DIM ? 0xFF6E82A0 : topColor);
            if (!top.isEmpty()) c.drawText(fitText(top, colW), lx, sy + sr + 80, p);

            // --- sağ sütun: yolculuk
            float rx = W * 0.9f;
            float y0 = H * 0.2f, step = Math.min(95f, H * 0.13f);
            stat(c, rx, y0, "ORTALAMA", avg);
            stat(c, rx, y0 + step, "EN YÜKSEK", max);
            stat(c, rx, y0 + step * 2, "SÜRE", dur);
            stat(c, rx, y0 + step * 3, "MESAFE", dist);

            // --- sayfa noktaları
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(0xFF3A414C);
            c.drawCircle(cx - 10, H - 18, 4, p);
            p.setColor(Ui.ACC);
            c.drawCircle(cx + 10, H - 18, 4, p);
        }

        private final String[] nums = new String[301];

        private String num(int v) {
            if (v < 0 || v > 300) return String.valueOf(v);
            String t = nums[v];
            return t != null ? t : (nums[v] = String.valueOf(v));
        }

        private void stat(Canvas c, float x, float y, String label, String val) {
            p.setTextAlign(Paint.Align.RIGHT);
            p.setTypeface(med);
            p.setTextSize(15);
            p.setLetterSpacing(0.1f);
            p.setColor(0xFF5A6E8C);
            c.drawText(label, x, y, p);
            p.setLetterSpacing(0f);
            p.setTypeface(light);
            p.setTextSize(30);
            p.setColor(0xFFDCE8F8);
            c.drawText(val, x, y + 36, p);
        }

        /** Hız sınırı levhası. */
        private void drawSign(Canvas c, float sx, float cy, float sr) {
            final float k = sr / 19f;
            boolean flash = over() && blink;
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            if (limit == 255) {
                p.setColor(0xFFF2F2F2);
                c.drawCircle(sx, cy, sr, p);
                p.setColor(0xFF333333);
                p.setStrokeWidth(2 * k);
                for (int q = -2; q <= 2; q++) {
                    float o = q * 4 * k;
                    c.drawLine(sx - sr * 0.6f + o, cy + sr * 0.6f + o, sx + sr * 0.6f + o, cy - sr * 0.6f + o, p);
                }
            } else {
                p.setColor(flash ? Ui.RED : 0xFFF7F7F7);
                c.drawCircle(sx, cy, sr, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(4.5f * k);
                p.setColor(Ui.RED);
                c.drawCircle(sx, cy, sr - 2.5f * k, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(flash ? 0xFFFFFFFF : 0xFF111111);
                String t = limit == 0 ? "?" : String.valueOf(limit);
                p.setTextSize((t.length() >= 3 ? 13 : 16) * k);
                p.setTypeface(UfukFont.semi());
                c.drawText(t, sx, cy + 5.5f * k, p);
            }
            if (est || cond) {
                p.setTypeface(med);
                p.setTextSize(12 * k);
                p.setColor(Ui.AMBER);
                c.drawText(cond ? "⏱" : "~", sx + sr + 4 * k, cy - sr + 8 * k, p);
            }
        }

        private boolean r0(String s) {
            return s.startsWith("yol dosyası") || s.startsWith("yakında");
        }

        private String fitText(String t, float max) {
            if (p.measureText(t) <= max) return t;
            while (t.length() > 1 && p.measureText(t + "…") > max) t = t.substring(0, t.length() - 1);
            return t + "…";
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        Drive.get(this).start();
    }
}
