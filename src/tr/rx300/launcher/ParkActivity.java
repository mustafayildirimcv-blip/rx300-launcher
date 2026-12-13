package tr.rx300.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

/**
 * Park yerleri: bulunduğun yere göre en yakından uzağa (P+R, ücretsiz süreli mağaza otoparkı, ücretli otopark).
 * Bir satıra dokununca ana ekran navigasyonu oraya rota başlatır (Nereye? ile aynı yol: MainActivity "nav_ll").
 */
public class ParkActivity extends Activity {
    // renkler: klasik koyu; Ufuk açıksa onCreate'te paletten
    private int BG = 0xFF0A0C10, CARD = 0xFF161B24, LINE = 0xFF2A313D, TXT = 0xFFF2F5FA, DIM = 0xFF8A93A3, ACCC = 0xFF8FE9FF, PRESS = 0xFF243042;
    private boolean ufukOn;

    private void ufukColors() {
        if (!Ufuk.enabled(this)) return;
        ufukOn = true;
        Ufuk.Pal pl = Ufuk.pal(this);
        BG = pl.dark ? pl.ground : pl.skyBot;
        CARD = Ufuk.mix(BG, pl.txt, pl.dark ? 0.06f : 0.04f);
        LINE = pl.line;
        TXT = pl.txt;
        DIM = pl.dim;
        ACCC = pl.acc;
        PRESS = Ufuk.mix(BG, pl.acc, 0.15f);
    }
    static final int C_PR = 0xFF3B82F6, C_PAID = 0xFFEF4444, C_SHOP = 0xFF10B981, C_FREE = 0xFF14B8A6;

    static int typeColor(int t) {
        return t == ParkData.PR ? C_PR : t == ParkData.PAID ? C_PAID : t == ParkData.FREE ? C_FREE : C_SHOP;
    }

    static String typeLabel(int t) {
        return t == ParkData.PR ? "P+R" : t == ParkData.PAID ? "Ücretli" : t == ParkData.FREE ? "Ücretsiz" : "Market (süreli ücretsiz)";
    }

    static String km(double km) {
        return km < 1 ? Math.round(km * 1000) + " m" : String.format(Locale.GERMANY, "%.1f km", km);
    }
    private static final int MAX_ROWS = 40;

    private LinearLayout list;
    private TextView status;
    private final TextView[] chips = new TextView[4];
    private int filter = -1; // -1 hepsi, yoksa ParkData türü
    private double refLat = Double.NaN, refLon;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** Sesli "park": ekranın ortasında öncelik sıralı ilk 3 yer (ParkPopup). */
    boolean popup() {
        return false;
    }

    /** OSM ücretsiz otopark listesini (res/raw/park_osm.txt) bir kez yükle. */
    static void ensureData(android.content.Context c) {
        if (ParkData.all().length > 0) return;
        try {
            int id = c.getResources().getIdentifier("park_osm", "raw", c.getPackageName());
            if (id != 0) ParkData.load(c.getResources().openRawResource(id));
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    static ParkActivity current;

    /** Tanıtım: filtre çipine basılmış gibi (ör. yalnız ücretli). */
    void demoFilter(int type) {
        int[] vals = {-1, ParkData.SHOP, ParkData.PR, ParkData.PAID};
        for (int i = 0; i < 4; i++) if (vals[i] == type && chips[i] != null) chips[i].performClick();
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        super.onDestroy();
    }

    @Override
    protected void onCreate(Bundle b) {
        current = this;
        super.onCreate(b);
        ufukColors();
        Ui.apply(this);   // ekran boyutuna göre ölçek (tasarım 1280×720)
        ensureData(this);
        if (popup()) {
            buildPopup();
            return;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(20), dp(14), dp(20), 0);
        if (ufukOn) {
            Ufuk.Pal pl = Ufuk.pal(this);
            root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{pl.skyTop, pl.skyBot, BG, BG}));
            root.setPadding(dp(36), dp(20), dp(36), 0);
            getWindow().setStatusBarColor(pl.skyTop);
        }

        // üst çubuk: geri + başlık + filtreler
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = chip("‹  Geri", false);
        if (ufukOn) Ufuk.styleBack(back, "Geri");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back, new LinearLayout.LayoutParams(-2, dp(56)));
        TextView title = new TextView(this);
        title.setText("Park");
        title.setTextColor(TXT);
        title.setTextSize(30);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        if (ufukOn) {
            title.setVisibility(View.GONE);       // başlık geri düğmesinde
            back.setText("‹   Park");
        }
        title.setPadding(dp(18), 0, dp(18), 0);
        top.addView(title);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout cr = new LinearLayout(this);
        String[] labels = {"Tümü", "Ücretsiz", "P+R", "Ücretli"};
        final int[] vals = {-1, ParkData.SHOP, ParkData.PR, ParkData.PAID};
        for (int i = 0; i < 4; i++) {
            final int f = vals[i];
            TextView c = chip(labels[i], i == 0);
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    filter = f;
                    for (int k = 0; k < 4; k++) styleChip(chips[k], vals[k] == f);
                    render();
                }
            });
            chips[i] = c;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(56));
            lp.leftMargin = dp(10);
            cr.addView(c, lp);
        }
        hs.addView(cr);
        top.addView(hs, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top);

        status = new TextView(this);
        status.setTextColor(DIM);
        status.setTextSize(16);
        status.setPadding(dp(4), dp(10), 0, dp(6));
        root.addView(status);
        if (ufukOn) {
            status.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            status.setPadding(dp(4), dp(14), 0, dp(12));
            View hz = new View(this);
            hz.setBackgroundColor(Ufuk.alpha(Ufuk.pal(this).acc, 0x99));
            root.addView(hz, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));
        }

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, dp(20));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(ufukOn ? root : LeftBar.wrap(this, root, LeftBar.PARK));
    }

    private void buildPopup() {
        android.widget.FrameLayout dim = new android.widget.FrameLayout(this);
        dim.setBackgroundColor(0xB0000000);
        dim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(22), dp(16), dp(22), dp(20));
        card.setClickable(true); // karta dokunmak pencereyi kapatmasın
        GradientDrawable cb = new GradientDrawable();
        cb.setColor(BG);
        cb.setCornerRadius(dp(22));
        cb.setStroke(dp(2), LINE);
        card.setBackground(cb);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText("En yakın park yerleri");
        t.setTextColor(TXT);
        t.setTextSize(26);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = chip("✕", false);
        x.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(x, new LinearLayout.LayoutParams(dp(64), dp(56)));
        card.addView(head);
        status = new TextView(this);
        status.setTextColor(DIM);
        status.setTextSize(16);
        status.setPadding(dp(2), dp(4), 0, dp(4));
        card.addView(status);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        card.addView(list);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(dp(960), -2, Gravity.CENTER);
        dim.addView(card, lp);
        setContentView(dim);
        // dokunulmazsa 30 sn sonra kendiliğinden kapanır
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                finish();
            }
        }, 30000);
    }

    @Override
    protected void onResume() {
        super.onResume();
        tick.run();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tick);
    }

    /** Konum değiştikçe (100 m'den fazla) listeyi yeniden sırala. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Location l = here();
            if (l != null) {
                boolean first = Double.isNaN(refLat);
                if (first || dist(refLat, refLon, l.getLatitude(), l.getLongitude()) > 0.1) {
                    refLat = l.getLatitude();
                    refLon = l.getLongitude();
                    render();
                }
            } else if (Double.isNaN(refLat) && list.getChildCount() == 0) {
                render();
            }
            ui.postDelayed(this, 5000);
        }
    };

    private Location here() {
        Location l = Drive.get(this).loc;
        if (l != null && System.currentTimeMillis() - l.getTime() < 30 * 60000L) return l;
        try {
            LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            Location g = lm == null ? null : lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (g != null) return g;
        } catch (SecurityException ignored) {
        }
        return l;
    }

    static double dist(double la1, double lo1, double la2, double lo2) {
        return ParkData.dist(la1, lo1, la2, lo2);
    }

    private void render() {
        boolean gps = !Double.isNaN(refLat);
        final double la = gps ? refLat : 48.1374, lo = gps ? refLon : 11.5755; // GPS yoksa Marienplatz
        ArrayList<Object[]> rows = new ArrayList<>();
        if (popup()) {
            rows.addAll(ParkData.top(la, lo, 3));
            status.setText(gps ? "Önce ücretsiz, sonra P+R, sonra ücretli · dokun: rota başlar" : "GPS yok — Münih merkezine göre");
            list.removeAllViews();
            for (Object[] r : rows) list.addView(row(r, dist(la, lo, (Double) r[4], (Double) r[5])));
            return;
        }
        for (Object[] r : ParkData.all()) {
            int t = (Integer) r[0];
            if (filter < 0 || t == filter || (filter == ParkData.SHOP && t == ParkData.FREE)) rows.add(r);
        }
        Collections.sort(rows, new Comparator<Object[]>() {
            @Override
            public int compare(Object[] x, Object[] y) {
                return Double.compare(dist(la, lo, (Double) x[4], (Double) x[5]), dist(la, lo, (Double) y[4], (Double) y[5]));
            }
        });
        status.setText((gps ? "Bulunduğun yere göre" : "GPS yok — Münih merkezine göre") + " · " + rows.size() + " yer · dokun: rota başlar");
        list.removeAllViews();
        int n = 0;
        for (Object[] r : rows) {
            if (n++ >= MAX_ROWS) break;
            list.addView(row(r, dist(la, lo, (Double) r[4], (Double) r[5])));
        }
    }

    private View row(final Object[] r, double km) {
        LinearLayout v = new LinearLayout(this);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(14), dp(8), dp(18), dp(8));
        StateListDrawable s = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(PRESS);
        dn.setCornerRadius(dp(16));
        GradientDrawable up = new GradientDrawable();
        up.setColor(CARD);
        up.setCornerRadius(dp(16));
        up.setStroke(1, LINE);
        s.addState(new int[]{android.R.attr.state_pressed}, dn);
        s.addState(new int[]{}, up);
        v.setBackground(s);
        v.setMinimumHeight(dp(84));
        if (ufukOn) {
            // kutusuz satır: basınca hafif vurgu, altında ince çizgi
            StateListDrawable us = new StateListDrawable();
            GradientDrawable udn = new GradientDrawable();
            udn.setColor(PRESS);
            udn.setCornerRadius(dp(12));
            us.addState(new int[]{android.R.attr.state_pressed}, udn);
            GradientDrawable uline = new GradientDrawable();
            uline.setColor(0);
            android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                    new android.graphics.drawable.ColorDrawable(LINE), new android.graphics.drawable.ColorDrawable(BG)});
            ld.setLayerInset(1, 0, 0, 0, Math.max(1, dp(1)));
            us.addState(new int[]{}, ld);
            v.setBackground(us);
            v.setPadding(dp(6), dp(10), dp(6), dp(10));
        }
        int type = (Integer) r[0];
        v.addView(new Badge(this, type, (String) r[3], ufukOn), new LinearLayout.LayoutParams(dp(ufukOn ? 56 : 64), dp(ufukOn ? 56 : 64)));

        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(16), 0, dp(12), 0);
        TextView t = new TextView(this);
        t.setText((String) r[1]);
        t.setTextColor(TXT);
        t.setTextSize(22);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tx.addView(t);
        TextView a = new TextView(this);
        String adr = (String) r[2];
        a.setText(adr == null || adr.isEmpty() ? (String) r[3] : r[3] + "  ·  " + adr);
        a.setTextColor(DIM);
        a.setTextSize(16);
        a.setSingleLine(true);
        a.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(a);
        v.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));

        TextView dd = new TextView(this);
        dd.setText(km(km));
        dd.setTextColor(TXT);
        dd.setTextSize(24);
        dd.setTypeface(Typeface.create(ufukOn ? "sans-serif-medium" : "sans-serif-light", Typeface.NORMAL));
        dd.setPadding(0, 0, dp(18), 0);
        v.addView(dd);
        if (ufukOn) a.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));

        TextView go = new TextView(this);
        go.setText("➤");
        go.setTextColor(0xFFFFFFFF);
        go.setTextSize(26);
        go.setGravity(Gravity.CENTER);
        GradientDrawable gb = new GradientDrawable();
        gb.setColor(C_PR);
        gb.setCornerRadius(dp(14));
        if (ufukOn) {
            Ufuk.Pal pl = Ufuk.pal(this);
            gb.setColor(Ufuk.alpha(pl.acc, 0x18));
            gb.setShape(GradientDrawable.OVAL);
            gb.setStroke(Math.max(1, Math.round(dp(1.5f))), pl.acc);
            go.setTextColor(pl.acc);
            go.setTextSize(22);
        }
        go.setBackground(gb);
        v.addView(go, new LinearLayout.LayoutParams(dp(64), dp(64)));

        View.OnClickListener nav = new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                Intent i = new Intent(ParkActivity.this, MainActivity.class);
                i.putExtra("nav_ll", String.format(Locale.US, "%.6f,%.6f", (Double) r[4], (Double) r[5]));
                i.putExtra("nav_name", (String) r[1]);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(i);
                finish();
            }
        };
        v.setOnClickListener(nav);
        go.setOnClickListener(nav);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        v.setLayoutParams(lp);
        return v;
    }

    private TextView chip(String text, boolean on) {
        TextView c = new TextView(this);
        c.setText(text);
        c.setTextSize(19);
        c.setGravity(Gravity.CENTER);
        c.setPadding(dp(20), 0, dp(20), 0);
        c.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        styleChip(c, on);
        return c;
    }

    private void styleChip(TextView c, boolean on) {
        if (ufukOn) {
            // sekme: yazı, seçiliyse kalın ve altı çizili
            Ufuk.Pal pl = Ufuk.pal(this);
            c.setTextColor(on ? pl.txt : pl.dim);
            c.setTypeface(Typeface.create(on ? "sans-serif-medium" : "sans-serif-light", Typeface.NORMAL));
            c.setTextSize(20);
            if (on) {
                android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                        new android.graphics.drawable.ColorDrawable(pl.acc)});
                ld.setLayerInset(0, dp(20), dp(44), dp(20), dp(9));
                c.setBackground(ld);
            } else c.setBackground(null);
            return;
        }
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(on ? C_PR : CARD);
        g.setStroke(1, on ? C_PR : LINE);
        c.setBackground(g);
        c.setTextColor(on ? 0xFFFFFFFF : TXT);
    }

    /** Sol rozet: P+R mavi, ücretli kırmızı "€", mağaza yeşil "60'" (ücretsiz dakika). */
    private static final class Badge extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final int type;
        private final String label;

        private final boolean outline;

        Badge(android.content.Context c, int type, String rule) {
            this(c, type, rule, false);
        }

        Badge(android.content.Context c, int type, String rule, boolean outline) {
            super(c);
            this.outline = outline;
            this.type = type;
            if (type == ParkData.PR) label = "P+R";
            else if (type == ParkData.PAID) label = "€";
            else {
                String m = rule.replaceAll("[^0-9].*$", "");
                label = m.isEmpty() ? "P" : rule.contains("saat") ? m + "s" : m + "'";
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            rf.set(0, 0, w, h);
            p.setColor(typeColor(type));
            if (outline) {
                // Ufuk: renkli ince halka, içinde aynı renkte yazı
                p.setStyle(Paint.Style.FILL);
                p.setColor((typeColor(type) & 0x00FFFFFF) | 0x22000000);
                c.drawCircle(w / 2, h / 2, w / 2 - 2, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.5f, w * 0.04f));
                p.setColor(typeColor(type));
                c.drawCircle(w / 2, h / 2, w / 2 - 2, p);
                p.setStyle(Paint.Style.FILL);
            } else {
                c.drawRoundRect(rf, w * 0.25f, w * 0.25f, p);
                p.setColor(0xFFFFFFFF);
            }
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(label.length() >= 3 ? h * 0.30f : h * 0.42f);
            c.drawText(label, w / 2, h / 2 - (p.descent() + p.ascent()) / 2, p);
        }
    }
}
