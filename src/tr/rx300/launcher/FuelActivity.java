package tr.rx300.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.location.Location;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.Locale;

/**
 * Üçüncü sayfa (göstergeden sonra sağdan sola kaydırınca): en yakın benzin istasyonları.
 * Solda liste, sağda harita. Bir istasyona dokununca ana ekranda navigasyon başlar.
 * Soldan sağa kaydırınca göstergeye döner. İstasyonlar internetsiz (OSM, res/raw/fuel_osm.txt).
 */
public class FuelActivity extends Activity implements Drive.Listener {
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
    static final int AMBER = 0xFFF59E0B;
    static final int MAX_ROWS = 15;

    private LinearLayout list;
    private TextView status;
    private MapView map;
    private View mapBox;
    private double sLat = Double.NaN, sLon;
    private boolean centered;
    private java.util.Map<Integer, Tankerkoenig.LiveInfo> liveMap = new java.util.HashMap<>();
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private int fetchSeq;

    static void ensureData(android.content.Context c) {
        if (FuelData.all().length > 0) return;
        try {
            int id = c.getResources().getIdentifier("fuel_osm", "raw", c.getPackageName());
            if (id != 0) FuelData.load(c.getResources().openRawResource(id));
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ufukColors();
        Ui.apply(this);
        ensureData(this);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setBackgroundColor(BG);
        root.setPadding(dp(20), dp(14), dp(14), dp(14));

        // sol: başlık + liste
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Benzin");
        title.setTextColor(TXT);
        title.setTextSize(30);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        if (ufukOn) {
            Ufuk.styleBack(title, "Benzin");
            title.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    finish();
                }
            });
            top.addView(title, new LinearLayout.LayoutParams(-2, -2));
            top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        } else top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView refreshBtn = new TextView(this);
        refreshBtn.setText("Fiyat Yenile");
        refreshBtn.setTextColor(ACCC);
        refreshBtn.setTextSize(13);
        refreshBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        refreshBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refreshPrices();
            }
        });
        top.addView(refreshBtn);
        TextView keyBtn = new TextView(this);
        keyBtn.setText("Anahtar");
        keyBtn.setTextColor(AMBER);
        keyBtn.setTextSize(13);
        keyBtn.setPadding(dp(8), dp(4), dp(10), dp(4));
        keyBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                promptApiKey();
            }
        });
        top.addView(keyBtn);
        top.addView(new Dots(this, 4, 3), new LinearLayout.LayoutParams(dp(80), dp(20)));
        left.addView(top);
        status = new TextView(this);
        status.setTextColor(DIM);
        status.setTextSize(16);
        status.setPadding(0, dp(4), 0, dp(10));
        left.addView(status);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        left.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(left, new LinearLayout.LayoutParams(0, -1, 44));

        // sağ: harita
        map = new MapView(this, new MapView.Listener() {
            @Override
            public void positionMapMode(float left, float centerY) {
                // Yakıt haritasında tam ekran düğmesi yok.
            }

            @Override
            public void onNavigate(double lat, double lon, String name) {
                go(lat, lon, name);
            }

            @Override
            public int coverBottom(View v) {
                return 0;
            }

            @Override
            public int coverRight(View v) {
                return 0;
            }

            @Override
            public void onStopNav() {
            }
        });
        if (ufukOn) map.setUfukFlat(true);
        map.setFuelPins(FuelData.all(), new Runnable() {
            @Override public void run() {
                finish();
            }
        });
        FrameLayout mb = new FrameLayout(this);
        mb.addView(map, new FrameLayout.LayoutParams(-1, -1));
        mapBox = mb;
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, -1, 56);
        mp.leftMargin = dp(16);
        root.addView(mb, mp);
        setContentView(ufukOn ? root : LeftBar.wrap(this, root, -1));
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.apply(this);
        Drive d = Drive.get(this);
        d.add(this);
        onDrive(d);
        if (Double.isNaN(sLat)) render(48.137, 11.575, false);   // konum yoksa Münih merkezi
    }

    @Override
    protected void onPause() {
        super.onPause();
        Drive.get(this).remove(this);
    }

    @Override
    public void onDrive(Drive d) {
        Location l = d.loc;
        if (l == null) return;
        map.setLocation(l);
        // 150 m'den fazla ilerlediysen listeyi yeniden sırala
        if (Double.isNaN(sLat) || ParkData.dist(sLat, sLon, l.getLatitude(), l.getLongitude()) > 0.15)
            render(l.getLatitude(), l.getLongitude(), true);
    }

    private void render(double lat, double lon, boolean gps) {
        if (gps) {
            sLat = lat;
            sLon = lon;
        }
        final List<Object[]> rows = FuelData.nearest(lat, lon, MAX_ROWS);
        rebuildRows(rows, lat, lon, gps);
        if (!centered && !rows.isEmpty()) {
            // haritayı en yakın birkaç istasyonu gösterecek kadar uzaklaştır
            double far = ParkData.dist(lat, lon, (Double) rows.get(Math.min(4, rows.size() - 1))[4], (Double) rows.get(Math.min(4, rows.size() - 1))[5]);
            float z = far < 1 ? 15f : far < 2.5 ? 14f : far < 5 ? 13f : 12f;
            map.showPoint(lat, lon, z);
            centered = gps;
        }
    }

    private void refreshPrices() {
        final String apiKey = getSharedPreferences("rx", MODE_PRIVATE).getString("tk_api_key", "").trim();
        if (apiKey.isEmpty()) {
            promptApiKey();
            return;
        }
        final double lat = Double.isNaN(sLat) ? 48.137 : sLat;
        final double lon = Double.isNaN(sLat) ? 11.575 : sLon;
        final boolean gps = !Double.isNaN(sLat);
        final List<Object[]> rows = FuelData.nearest(lat, lon, MAX_ROWS);
        if (rows.isEmpty()) return;
        status.setText("Fiyatlar güncelleniyor…");
        final int seq = ++fetchSeq;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final java.util.Map<Integer, Tankerkoenig.LiveInfo> res = Tankerkoenig.fetch(lat, lon, apiKey, rows, true);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (seq != fetchSeq || isFinishing()) return;
                        if (res.isEmpty()) {
                            status.setText("Fiyat alınamadı (internet veya API anahtarını kontrol et)");
                            return;
                        }
                        liveMap = res;
                        rebuildRows(rows, lat, lon, gps);
                    }
                });
            }
        }, "tankerkoenig").start();
    }

    private void rebuildRows(List<Object[]> rows, double lat, double lon, boolean gps) {
        list.removeAllViews();
        for (int i = 0; i < rows.size(); i++) {
            Object[] r = rows.get(i);
            View v = row(r, ParkData.dist(lat, lon, (Double) r[4], (Double) r[5]), liveMap.get(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(8);
            list.addView(v, lp);
        }
        String key = getSharedPreferences("rx", MODE_PRIVATE).getString("tk_api_key", "");
        String base = gps ? "Bulunduğun yere en yakın " + rows.size() + " istasyon" : "Konum bekleniyor · Münih merkezine göre";
        status.setText(key.isEmpty() ? base + " · Canlı € için 'Anahtar' ekle" : (liveMap.isEmpty() ? base + " · Fiyatlar için 'Fiyat Yenile'ye bas" : base));
    }

    private void promptApiKey() {
        final android.widget.EditText ed = new android.widget.EditText(this);
        ed.setHint("Tankerkönig API Key");
        ed.setText(getSharedPreferences("rx", MODE_PRIVATE).getString("tk_api_key", ""));
        ed.setSingleLine(true);
        new android.app.AlertDialog.Builder(this)
                .setTitle("Tankerkönig Canlı Fiyat Anahtarı")
                .setMessage("Ücretsiz anahtar: creativecommons.tankerkoenig.de")
                .setView(ed)
                .setPositiveButton("Kaydet", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        getSharedPreferences("rx", MODE_PRIVATE).edit()
                                .putString("tk_api_key", ed.getText().toString().trim()).apply();
                        render(Double.isNaN(sLat) ? 48.137 : sLat, Double.isNaN(sLat) ? 11.575 : sLon, !Double.isNaN(sLat));
                    }
                })
                .setNegativeButton("İptal", null)
                .show();
    }

    private View row(final Object[] r, double km, Tankerkoenig.LiveInfo live) {
        LinearLayout v = new LinearLayout(this);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(14), dp(8), dp(16), dp(8));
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
        v.setMinimumHeight(dp(80));

        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(4), 0, dp(10), 0);
        LinearLayout line1 = new LinearLayout(this);
        line1.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText(FuelData.title(r));
        t.setTextColor(TXT);
        t.setTextSize(22);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        line1.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (live != null) {
            TextView h = new TextView(this);
            h.setText(live.isOpen ? "AÇIK" : "KAPALI");
            int col = live.isOpen ? 0xFF22C55E : 0xFFEF4444;
            h.setTextColor(col);
            h.setTextSize(12);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            h.setPadding(dp(8), dp(2), dp(8), dp(2));
            GradientDrawable hb = new GradientDrawable();
            hb.setCornerRadius(dp(8));
            hb.setStroke(Math.max(1, dp(1)), col);
            h.setBackground(hb);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-2, -2);
            hp.leftMargin = dp(8);
            line1.addView(h, hp);
        } else if ((Boolean) r[3]) {
            TextView h = new TextView(this);
            h.setText("24 SAAT");
            h.setTextColor(0xFF22C55E);
            h.setTextSize(12);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            h.setPadding(dp(8), dp(2), dp(8), dp(2));
            GradientDrawable hb = new GradientDrawable();
            hb.setCornerRadius(dp(8));
            hb.setStroke(Math.max(1, dp(1)), 0xFF22C55E);
            h.setBackground(hb);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-2, -2);
            hp.leftMargin = dp(8);
            line1.addView(h, hp);
        }
        tx.addView(line1);
        if (live != null) {
            String prices = live.formatPrices();
            if (!prices.isEmpty()) {
                TextView pr = new TextView(this);
                pr.setText(prices);
                pr.setTextColor(AMBER);
                pr.setTextSize(14);
                pr.setTypeface(Typeface.DEFAULT_BOLD);
                pr.setSingleLine(true);
                tx.addView(pr);
            }
        }
        TextView a = new TextView(this);
        String addr = (String) r[2];
        String nm = (String) r[0];
        String baseAddr = !addr.isEmpty() ? addr : (!nm.equals(FuelData.title(r)) ? nm : "Adres bilgisi yok");
        String hrs = r.length >= 7 ? (String) r[6] : "";
        if ((Boolean) r[3]) a.setText(baseAddr + "  •  00:00–24:00 (24 Saat)");
        else if (hrs != null && !hrs.isEmpty()) a.setText(baseAddr + "  •  Saat: " + hrs);
        else a.setText(baseAddr);
        a.setTextColor(DIM);
        a.setTextSize(15);
        a.setSingleLine(true);
        a.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(a);
        v.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));

        TextView dd = new TextView(this);
        dd.setText(ParkActivity.km(km));
        dd.setTextColor(AMBER);
        dd.setTextSize(22);
        dd.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        v.addView(dd);
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                go((Double) r[4], (Double) r[5], FuelData.title(r));
            }
        });
        v.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View x) {
                // uzun basınca sadece haritada göster
                map.showPoint((Double) r[4], (Double) r[5], 15.5f);
                map.select(r);
                return true;
            }
        });
        return v;
    }

    /** Ana ekrana dön ve oraya navigasyonu başlat. */
    private void go(double lat, double lon, String name) {
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra("nav_ll", String.format(Locale.US, "%.6f,%.6f", lat, lon));
        i.putExtra("nav_name", name);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(i);
        if (SpeedActivity.current != null) SpeedActivity.current.finish();
        finish();
    }

    // ---------------------------------------------------------------- kaydırma: soldan sağa → gösterge
    private float swX, swY;
    private boolean swOk;

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                swX = e.getRawX();
                swY = e.getRawY();
                int[] xy = new int[2];
                mapBox.getLocationOnScreen(xy);
                swOk = swX < xy[0];          // harita kaydırmasıyla karışmasın: sadece liste tarafında
                break;
            case MotionEvent.ACTION_UP:
                float dx = e.getRawX() - swX, dy = e.getRawY() - swY;
                if (swOk && dx > dp(140) && Math.abs(dy) < Math.abs(dx) * 0.6f) {
                    swOk = false;
                    finish();
                    e.setAction(MotionEvent.ACTION_CANCEL);
                }
                break;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    /** Sayfa göstergesi: klima · ana ekran · gösterge · benzin; bulunulan sayfa dolu. */
    static final class Dots extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int n, at;

        Dots(android.content.Context c, int n, int at) {
            super(c);
            this.n = n;
            this.at = at;
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float r = getHeight() * 0.22f, gap = getWidth() / (float) n;
            for (int i = 0; i < n; i++) {
                p.setColor(i == at ? AMBER : 0xFF3A4250);
                c.drawCircle(gap * i + gap / 2, getHeight() / 2f, r, p);
            }
        }
    }
}
