package tr.rx300.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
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
        Toast.makeText(this, "roads.bin dosyasını seç (Download klasöründe)", Toast.LENGTH_LONG).show();
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, 55);
        } catch (Throwable t) {
            Toast.makeText(this, "Dosya seçici açılamadı", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, final android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 55 || res != RESULT_OK || data == null || data.getData() == null) return;
        Toast.makeText(this, "Yol dosyası kopyalanıyor…", Toast.LENGTH_SHORT).show();
        new Thread() {
            @Override
            public void run() {
                final boolean ok = Drive.get(SpeedActivity.this).importRoads(data.getData());
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(SpeedActivity.this, ok ? "Yol dosyası yüklendi" : "Bu dosya roads.bin değil", Toast.LENGTH_LONG).show();
                        if (!ok) asked = false;
                    }
                });
            }
        }.start();
    }
    private final Handler h = new Handler();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(OemConsole.BG);
        getWindow().setNavigationBarColor(OemConsole.BG);
        g = new Gauge(this);
        setContentView(g);
    }

    @Override
    protected void onResume() {
        super.onResume();
        current = this;
        Drive.get(this).add(this);
        Drive.askLocation(this);
        NavTurnReceiver.init(this);
        NavTurn.listener = new NavTurn.Listener() {
            @Override
            public void onTurn() {
                g.postInvalidate();
            }
        };
        if (Drive.get(this).noPermission) g.update(Drive.get(this));
        h.post(blink);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (current == this) current = null;
        Drive.get(this).remove(this);
        NavTurn.listener = null;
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
            boolean na = NavTurn.active();
            if (g.over() || na || na != g.navShown) g.invalidate();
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
        static final int N = 48;
        static final float START = 150f, SWEEP = 240f;

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Typeface thin = Typeface.create("sans-serif-thin", Typeface.NORMAL);
        private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
        private final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        private final RectF rf = new RectF();

        float shown = 0, target = 0;
        boolean hasFix;
        int limit = -1;
        boolean est, cond;
        String road = "", top = "";
        int topColor = OemConsole.DIM;
        String avg = "--", max = "--", dur = "--", dist = "--";
        boolean blink;
        private float downX, downY;

        Gauge(Context c) {
            super(c);
            setBackgroundColor(OemConsole.BG);
            top = "GPS aranıyor…";
            setOnLongClickListener(new OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    if (Math.abs(downX - getWidth() / 2f) > getWidth() * 0.3f) {
                        Drive.get(getContext()).resetTrip();
                        Toast.makeText(getContext(), "Yolculuk sıfırlandı", Toast.LENGTH_SHORT).show();
                        avg = max = dur = dist = "--";
                        invalidate();
                    }
                    return true;
                }
            });
        }

        boolean over() {
            return limit > 0 && limit < 255 && Math.round(target) > limit + 5;
        }

        void update(Drive d) {
            hasFix = d.loc != null;
            if (d.noPermission) {
                top = "Konum izni yok";
                topColor = RoadViews.AMBER;
                invalidate();
                return;
            }
            target = (float) d.kmh;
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
            topColor = OemConsole.DIM;
            if (r != null) {
                if (r.camDist >= 0) {
                    info = "RADAR " + (int) (Math.round(r.camDist / 10.0) * 10) + " m" + (r.camLimit > 0 && r.camLimit < 255 ? " · " + r.camLimit : "");
                    topColor = RoadViews.AMBER;
                } else if (r.nextLimit > 0) {
                    info = (int) (Math.round(r.nextDist / 50.0) * 50) + " m → " + (r.nextLimit == 255 ? "sınırsız" : String.valueOf(r.nextLimit));
                    if (r.nextLimit < r.limit || r.limit == 255) topColor = RoadViews.AMBER;
                } else if (r.tunnel) {
                    info = "TÜNEL";
                } else if (r.conditional) {
                    info = "saatli sınır";
                    topColor = RoadViews.AMBER;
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
                if (Math.abs(dx) < 20 && Math.abs(dy) < 20 && road.startsWith("yol dosyası")) {
                    pickRoads();
                    return true;
                }
                if (dx > OemConsole.dp(getContext(), 140) && Math.abs(dy) < Math.abs(dx) * 0.6f) {
                    cancelLongPress();
                    finish();
                    return true;
                }
            }
            return super.onTouchEvent(e);
        }

        private float ang(float v) {
            return START + SWEEP * Math.max(0, Math.min(MAX, v)) / MAX;
        }

        private int mix(int a, int b, float t) {
            int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
            int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
            return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight();
            float cx = W / 2f, cy = H * 0.55f;
            float R = Math.min(H * 0.42f, 270f);
            float segLen = R * 0.11f;

            // değeri yumuşak yaklaştır
            float diff = target - shown;
            if (Math.abs(diff) > 0.2f) {
                shown += diff * 0.22f;
                postInvalidateOnAnimation();
            } else shown = target;

            boolean lim = limit > 0 && limit < 255;
            boolean ov = over();

            // --- segmentler
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.BUTT);
            for (int i = 0; i < N; i++) {
                float v = (i + 0.5f) * MAX / N;
                double a = Math.toRadians(ang(v));
                float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                float r0 = R - segLen, r1 = R;
                boolean lit = hasFix && v <= shown;
                boolean beyond = lim && v > limit;
                int col;
                if (lit) col = beyond ? RoadViews.RED : mix(0xFF2F6BFF, 0xFF8FE9FF, (float) i / N);
                else col = beyond ? 0xFF3A1C22 : 0xFF1C222C;
                if (lit) {
                    p.setColor((col & 0x00FFFFFF) | 0x33000000);
                    p.setStrokeWidth(R * 0.075f);
                    c.drawLine(cx + cos * (r0 - 3), cy + sin * (r0 - 3), cx + cos * (r1 + 3), cy + sin * (r1 + 3), p);
                }
                p.setColor(col);
                p.setStrokeWidth(R * 0.036f);
                c.drawLine(cx + cos * r0, cy + sin * r0, cx + cos * r1, cy + sin * r1, p);
            }

            // --- ölçek rakamları
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(light);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(R * 0.065f);
            p.setColor(OemConsole.DIM);
            for (int v = 0; v <= MAX; v += 50) {
                double a = Math.toRadians(ang(v));
                float rr = R - segLen - R * 0.13f;
                c.drawText(num(v), cx + (float) Math.cos(a) * rr, cy + (float) Math.sin(a) * rr + R * 0.024f, p);
            }

            // --- sınır işareti
            if (lim && limit <= MAX) {
                double a = Math.toRadians(ang(limit));
                p.setColor(RoadViews.RED);
                float rr = R + R * 0.07f;
                c.drawCircle(cx + (float) Math.cos(a) * rr, cy + (float) Math.sin(a) * rr, R * 0.025f, p);
            }

            // --- hız
            p.setTypeface(thin);
            p.setTextSize(R * 0.78f);
            p.setColor(ov && blink ? RoadViews.RED : ov ? 0xFFFF8A80 : 0xFFF2F5FA);
            String sp = hasFix ? String.valueOf(Math.round(target)) : "--";
            c.drawText(sp, cx, cy + R * 0.20f, p);
            p.setTypeface(light);
            p.setTextSize(R * 0.085f);
            p.setColor(OemConsole.DIM);
            c.drawText("km/sa", cx, cy + R * 0.38f, p);

            // --- levha + yol hapı
            drawPill(c, cx, cy + R * 0.60f, R);

            // --- üst satır
            p.setTypeface(med);
            p.setTextSize(15);
            p.setLetterSpacing(0.08f);
            p.setColor(topColor);
            c.drawText(top, cx, Math.max(34, cy - R - R * 0.22f), p);
            p.setLetterSpacing(0f);

            // --- yan istatistikler
            float lx = W * 0.14f, rx = W * 0.86f;
            stat(c, lx, cy - R * 0.38f, "ORTALAMA", avg);
            stat(c, lx, cy + R * 0.10f, "EN YÜKSEK", max);
            stat(c, rx, cy - R * 0.38f, "SÜRE", dur);
            stat(c, rx, cy + R * 0.10f, "MESAFE", dist);

            // --- Navit sıradaki dönüş kartı
            navShown = NavTurn.active();
            if (navShown) drawTurnCard(c, 24, 24);

            // --- sayfa noktaları
            p.setColor(0xFF3A414C);
            c.drawCircle(cx - 10, H - 18, 4, p);
            p.setColor(OemConsole.ACC);
            c.drawCircle(cx + 10, H - 18, 4, p);
        }

        private final String[] nums = new String[301];

        private String num(int v) {
            if (v < 0 || v > 300) return String.valueOf(v);
            String t = nums[v];
            return t != null ? t : (nums[v] = String.valueOf(v));
        }

        private final android.graphics.RectF uo = new android.graphics.RectF();
        boolean navShown;
        private final android.graphics.RectF card = new android.graphics.RectF();
        private final android.graphics.Path ap = new android.graphics.Path();

        private static final int CARD_BG = 0xEB161B24, ARROW = 0xFF8FE9FF;

        /** Koyu cam kart (A): parıltılı ok, ince mesafe, soluk sokak adı. */
        private void drawTurnCard(Canvas c, float x, float y) {
            float w = 360, hh = 112;
            card.set(x + 0.5f, y + 0.5f, x + w - 0.5f, y + hh - 0.5f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(CARD_BG);
            c.drawRoundRect(card, 22, 22, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1);
            p.setColor(0xFF3C4656);
            c.drawRoundRect(card, 22, 22, p);
            // ok + hafif parıltı
            p.setShadowLayer(10, 0, 0, 0x7A8FE9FF);
            drawArrow(c, x + 58, y + 56, 76);
            p.clearShadowLayer();
            // mesafe: sayı ince ve büyük, birim küçük ve soluk
            String d = NavTurn.distText().trim();
            String num = d, unit = "";
            int sp = d.lastIndexOf(' ');
            if (sp > 0) {
                num = d.substring(0, sp);
                unit = d.substring(sp + 1);
            }
            num = num.replace('.', ',');
            if (NavTurn.kind == NavTurn.Kind.DEST && d.isEmpty()) num = "Varış";
            float tx = x + 116;
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(thin);
            p.setTextSize(52);
            p.setColor(0xFFF2F5FA);
            c.drawText(num, tx, y + 62, p);
            float nw = p.measureText(num);
            if (!unit.isEmpty()) {
                p.setTypeface(light);
                p.setTextSize(22);
                p.setColor(OemConsole.DIM);
                c.drawText(unit, tx + nw + 8, y + 62, p);
            }
            if (!street().isEmpty()) {
                p.setTypeface(med);
                p.setTextSize(21);
                p.setColor(0xFFAAB2C0);
                c.drawText(fit(street(), w - 116 - 18), tx, y + 92, p);
            }
        }

        private String street() {
            return NavTurn.street == null ? "" : NavTurn.street;
        }

        private String fit(String t, float max) {
            if (p.measureText(t) <= max) return t;
            while (t.length() > 1 && p.measureText(t + "…") > max) t = t.substring(0, t.length() - 1);
            return t + "…";
        }

        /** Dönüş oku; s = kutu boyu. */
        private void drawArrow(Canvas c, float cx, float cy, float s) {
            NavTurn.Kind k = NavTurn.kind;
            float sg = NavTurn.left ? -1 : 1;
            float sw = s * 0.10f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(ARROW);
            float bx = cx, by = cy + s * 0.44f;
            if (k == NavTurn.Kind.DEST) {
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy - s * 0.12f, s * 0.24f, p);
                ap.reset();
                ap.moveTo(cx - s * 0.2f, cy - s * 0.02f);
                ap.lineTo(cx + s * 0.2f, cy - s * 0.02f);
                ap.lineTo(cx, cy + s * 0.42f);
                ap.close();
                c.drawPath(ap, p);
                p.setColor(CARD_BG | 0xFF000000);
                c.drawCircle(cx, cy - s * 0.12f, s * 0.1f, p);
                p.setStyle(Paint.Style.FILL);
                return;
            }
            if (k == NavTurn.Kind.UTURN) {
                float rx = s * 0.17f, x0 = cx - sg * rx;
                ap.reset();
                ap.moveTo(cx + sg * rx, by);
                ap.lineTo(cx + sg * rx, cy - s * 0.1f);
                android.graphics.RectF o = uo;
                o.set(cx - rx, cy - s * 0.1f - rx, cx + rx, cy - s * 0.1f + rx);
                ap.arcTo(o, 0, sg > 0 ? -180 : 180);
                ap.lineTo(x0, cy + s * 0.1f);
                c.drawPath(ap, p);
                head(c, x0, cy + s * 0.2f, 180, s);
                p.setStyle(Paint.Style.FILL);
                return;
            }
            if (k == NavTurn.Kind.ROUNDABOUT) {
                float r = s * 0.17f, ry = cy - s * 0.06f;
                c.drawCircle(cx, ry, r, p);
                c.drawLine(cx, by, cx, ry + r, p);
                double a = Math.toRadians(-90 + sg * 45);
                float ex = cx + (float) Math.cos(a) * r, ey = ry + (float) Math.sin(a) * r;
                float tx = cx + (float) Math.cos(a) * (r + s * 0.24f), ty = ry + (float) Math.sin(a) * (r + s * 0.24f);
                c.drawLine(ex, ey, tx, ty, p);
                head(c, tx, ty, sg * 45, s);
                p.setStyle(Paint.Style.FILL);
                return;
            }
            float ang;
            switch (k) {
                case SLIGHT:
                case KEEP:
                case EXIT:
                    ang = 40;
                    break;
                case TURN:
                    ang = 90;
                    break;
                case SHARP:
                    ang = 135;
                    break;
                default:
                    ang = 0;
            }
            ang *= sg;
            float shift = -sg * (ang == 0 ? 0 : s * 0.12f);
            boolean sharp = Math.abs(ang) > 100;
            float jx = bx + shift, jy = sharp ? cy - s * 0.22f : cy + s * 0.02f;
            float len = s * (sharp ? 0.36f : 0.38f);
            double a = Math.toRadians(ang - 90);
            float tx = jx + (float) Math.cos(a) * len, ty = jy + (float) Math.sin(a) * len;
            if (ang == 0) {
                ty = cy - s * 0.36f;
                tx = jx;
            }
            ap.reset();
            ap.moveTo(bx + shift, by);
            ap.lineTo(jx, jy);
            ap.lineTo(tx, ty);
            if (k == NavTurn.Kind.KEEP || k == NavTurn.Kind.EXIT) {
                // yanında devam eden ana yol, soluk
                p.setColor(0xFF3E5A66);
                p.setStrokeWidth(sw * 0.6f);
                c.drawLine(jx, jy, jx, cy - s * 0.36f, p);
                p.setColor(ARROW);
                p.setStrokeWidth(sw);
            }
            c.drawPath(ap, p);
            head(c, tx, ty, ang, s);
            p.setStyle(Paint.Style.FILL);
        }

        /** Ok başı; ang: 0 = yukarı, + saat yönü. */
        private void head(Canvas c, float x, float y, float ang, float s) {
            p.setStyle(Paint.Style.FILL);
            double a = Math.toRadians(ang - 90);
            float L = s * 0.24f, W2 = s * 0.17f;
            float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
            float px = -dy, py = dx;
            ap.reset();
            ap.moveTo(x + dx * L * 0.55f, y + dy * L * 0.55f);
            ap.lineTo(x - dx * L * 0.45f + px * W2, y - dy * L * 0.45f + py * W2);
            ap.lineTo(x - dx * L * 0.45f - px * W2, y - dy * L * 0.45f - py * W2);
            ap.close();
            c.drawPath(ap, p);
            p.setStyle(Paint.Style.STROKE);
        }

        private void stat(Canvas c, float x, float y, String label, String val) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(med);
            p.setTextSize(13);
            p.setLetterSpacing(0.1f);
            p.setColor(OemConsole.DIM);
            c.drawText(label, x, y, p);
            p.setLetterSpacing(0f);
            p.setTypeface(light);
            p.setTextSize(40);
            p.setColor(OemConsole.TXT);
            c.drawText(val, x, y + 50, p);
        }

        private boolean r0(String s) {
            return s.startsWith("yol dosyası") || s.startsWith("yakında");
        }

        private void drawPill(Canvas c, float cx, float cy, float R) {
            boolean sign = limit >= 0;
            if (!sign && road.isEmpty()) return;
            float sr = 19;
            p.setTypeface(med);
            p.setTextSize(19);
            float tw = road.isEmpty() ? 0 : p.measureText(road);
            float w = (sign ? sr * 2 + 12 : 0) + (tw > 0 ? tw + 28 : 0) + 16;
            w = Math.max(w, 70);
            float hh = 26;
            rf.set(cx - w / 2, cy - hh, cx + w / 2, cy + hh);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f);
            p.setColor(OemConsole.LINE);
            c.drawRoundRect(rf, hh, hh, p);
            p.setStyle(Paint.Style.FILL);
            float x = rf.left + 10;
            if (sign) {
                float sx = x + sr;
                boolean flash = over() && blink;
                if (limit == 255) {
                    p.setColor(0xFFF2F2F2);
                    c.drawCircle(sx, cy, sr, p);
                    p.setColor(0xFF333333);
                    p.setStrokeWidth(2);
                    for (int k = -2; k <= 2; k++) {
                        float o = k * 4;
                        c.drawLine(sx - sr * 0.6f + o, cy + sr * 0.6f + o, sx + sr * 0.6f + o, cy - sr * 0.6f + o, p);
                    }
                } else {
                    p.setColor(flash ? RoadViews.RED : 0xFFF7F7F7);
                    c.drawCircle(sx, cy, sr, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(4.5f);
                    p.setColor(RoadViews.RED);
                    c.drawCircle(sx, cy, sr - 2.5f, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(flash ? 0xFFFFFFFF : 0xFF111111);
                    String t = limit == 0 ? "?" : String.valueOf(limit);
                    p.setTextSize(t.length() >= 3 ? 13 : 16);
                    p.setTypeface(Typeface.DEFAULT_BOLD);
                    c.drawText(t, sx, cy + 5.5f, p);
                }
                if (est || cond) {
                    p.setTypeface(med);
                    p.setTextSize(12);
                    p.setColor(RoadViews.AMBER);
                    c.drawText(cond ? "⏱" : "~", sx + sr + 2, cy - sr + 8, p);
                }
                x += sr * 2 + 12;
            }
            if (tw > 0) {
                p.setTypeface(med);
                p.setTextSize(19);
                p.setTextAlign(Paint.Align.LEFT);
                p.setColor(r0(road) ? RoadViews.AMBER : OemConsole.TXT);
                c.drawText(road, x + 6, cy + 7, p);
                p.setTextAlign(Paint.Align.CENTER);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        Drive.get(this).start();
    }
}
