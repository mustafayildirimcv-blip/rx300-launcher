package tr.rx300.launcher;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;

/**
 * Kullanicinin Ev (place_ev) ve Is (place_is) koordinatlarini
 * adres arayarak veya mevcut GPS konumundan tek dokunusla kaydettigi ekran.
 */
public class MyAddressActivity extends Activity {
    // renkler: klasik; Ufuk açıksa onCreate'te paletten
    private int CARD = 0xFF141821, LINE = 0xFF2A313D, TXT = 0xFFF2F5FA, DIM = 0xFF8A93A3, ACC = 0xFF8FE9FF;
    private int BGc = MainActivity.BG, GOLDc = MainActivity.GOLD, TEXTc = MainActivity.TEXT, GDIMc = MainActivity.GOLD_DIM;
    private boolean ufukOn;

    private void ufukColors() {
        if (!Ufuk.enabled(this)) return;
        ufukOn = true;
        Ufuk.Pal pl = Ufuk.pal(this);
        BGc = pl.dark ? pl.ground : pl.skyBot;
        CARD = Ufuk.mix(BGc, pl.txt, pl.dark ? 0.06f : 0.045f);
        LINE = pl.line;
        TXT = TEXTc = GOLDc = pl.txt;
        DIM = GDIMc = pl.dim;
        ACC = pl.acc;
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private TextView homeCurV, workCurV, statusV;
    private EditText homeEd, workEd;
    private AddressIndex ixCache;

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ufukColors();
        Ui.apply(this);
        getWindow().setStatusBarColor(BGc);
        getWindow().setNavigationBarColor(BGc);
        prefs = getSharedPreferences("rx", MODE_PRIVATE);
        if (ufukOn) {
            buildUfuk();
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(MainActivity.background(this));
        root.setPadding(dp(28), dp(18), dp(28), dp(16));

        TextView back = new TextView(this);
        back.setText("‹  My Address");
        back.setTextColor(GOLDc);
        back.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        back.setTypeface(MainActivity.light());
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        root.addView(back);

        statusV = new TextView(this);
        statusV.setTextColor(DIM);
        statusV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        statusV.setPadding(dp(4), dp(4), 0, dp(10));
        statusV.setText("Ev ve İş adreslerini buradan bağımsız olarak kaydedebilirsin.");
        root.addView(statusV);

        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        homeEd = new EditText(this);
        homeCurV = new TextView(this);
        body.addView(buildPlaceCard("Ev Adresi (Ev)", "place_ev", Places.HOME_LL,
                "Örn: Marienplatz 1, München", homeEd, homeCurV));

        workEd = new EditText(this);
        workCurV = new TextView(this);
        LinearLayout wCard = buildPlaceCard("İş Adresi (İş)", "place_is", Places.WORK_LL,
                "Örn: Parkring 57, Garching", workEd, workCurV);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(-1, -2);
        wLp.topMargin = dp(14);
        body.addView(wCard, wLp);

        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(ufukOn ? root : LeftBar.wrap(this, root, LeftBar.APPS));
        refreshLabels();
    }

    // ---------------------------------------------------------------- Ufuk tasarımı
    /**
     * Kutusuz düzen: üstte gökyüzü ve ince başlık, ufuk çizgisi; altında iki sütun (Ev | İş).
     * Her sütunda kayıtlı konum, altı çizili giriş alanı ve iki ince çerçeveli düğme.
     */
    private void buildUfuk() {
        Ufuk.Pal pl = Ufuk.pal(this);
        int bg = pl.dark ? pl.ground : pl.skyBot;
        getWindow().setStatusBarColor(pl.skyTop);
        getWindow().setNavigationBarColor(bg);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{pl.skyTop, pl.skyBot, bg, bg}));
        root.setPadding(dp(40), dp(22), dp(40), dp(18));

        TextView back = new TextView(this);
        back.setText("‹  Adreslerim");
        back.setTextColor(pl.dim);
        back.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        back.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        root.addView(back);

        TextView big = new TextView(this);
        big.setText("Ev ve İş");
        big.setTextColor(pl.txt);
        big.setTextSize(TypedValue.COMPLEX_UNIT_SP, 46);
        big.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        big.setPadding(0, dp(18), 0, 0);
        root.addView(big);

        statusV = new TextView(this);
        statusV.setTextColor(pl.dim);
        statusV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        statusV.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        statusV.setText("“Eve git”, “işe git” ve ana ekrandaki kısayollar bu adresleri kullanır.");
        statusV.setPadding(0, dp(4), 0, dp(18));
        root.addView(statusV);

        View hz = new View(this);
        hz.setBackgroundColor(Ufuk.alpha(pl.acc, 0x99));
        root.addView(hz, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));

        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.HORIZONTAL);
        cols.setPadding(0, dp(22), 0, 0);
        homeEd = new EditText(this);
        homeCurV = new TextView(this);
        workEd = new EditText(this);
        workCurV = new TextView(this);
        cols.addView(ufukColumn(pl, "EV", "place_ev", "Ev", "Örn: Marienplatz 1, München", homeEd, homeCurV), new LinearLayout.LayoutParams(0, -2, 1f));
        View gap = new View(this);
        gap.setBackgroundColor(pl.line);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Math.max(1, dp(1)), -1);
        gl.leftMargin = dp(36);
        gl.rightMargin = dp(36);
        cols.addView(gap, gl);
        cols.addView(ufukColumn(pl, "İŞ", "place_is", "İş", "Örn: Parkring 57, Garching", workEd, workCurV), new LinearLayout.LayoutParams(0, -2, 1f));
        ScrollView sv = new ScrollView(this);
        sv.addView(cols);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        refreshLabels();
    }

    private LinearLayout ufukColumn(Ufuk.Pal pl, String head, final String key, final String label, String hint,
                                    final EditText ed, TextView curV) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView h = new TextView(this);
        h.setText(head);
        h.setTextColor(pl.acc);
        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        h.setLetterSpacing(0.3f);
        h.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        col.addView(h);
        curV.setTextColor(pl.txt);
        curV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        curV.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        curV.setPadding(0, dp(6), 0, dp(14));
        col.addView(curV);
        ed.setHint(hint);
        ed.setHintTextColor(pl.faint);
        ed.setTextColor(pl.txt);
        ed.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        ed.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        ed.setSingleLine(true);
        ed.setBackground(null);
        ed.setPadding(0, dp(8), 0, dp(8));
        col.addView(ed);
        View line = new View(this);
        line.setBackgroundColor(pl.acc);
        col.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));
        LinearLayout btns = new LinearLayout(this);
        btns.setPadding(0, dp(16), 0, 0);
        TextView save = ufukBtn(pl, "Ara ve kaydet", true);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resolveAndSave(key, label, ed.getText().toString().trim());
            }
        });
        btns.addView(save);
        TextView gps = ufukBtn(pl, "Şu anki konum", false);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, -2);
        gp.leftMargin = dp(12);
        gps.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveCurrentGps(key, label);
            }
        });
        btns.addView(gps, gp);
        col.addView(btns);
        return col;
    }

    private TextView ufukBtn(Ufuk.Pal pl, String t, boolean primary) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(primary ? pl.acc : pl.dim);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        v.setTypeface(Typeface.create(primary ? "sans-serif-medium" : "sans-serif-light", Typeface.NORMAL));
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(20), dp(11), dp(20), dp(11));
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? Ufuk.alpha(pl.acc, 0x14) : 0);
        g.setCornerRadius(dp(24));
        g.setStroke(Math.max(1, dp(1)), primary ? pl.acc : pl.line);
        v.setBackground(g);
        return v;
    }

    private LinearLayout buildPlaceCard(final String title, final String key, final String fallback,
                                        String hint, final EditText ed, final TextView curV) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(16), dp(20), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(16));
        bg.setStroke(1, LINE);
        card.setBackground(bg);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(GOLDc);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        hdr.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));

        curV.setTextColor(ACC);
        curV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        hdr.addView(curV);
        card.addView(hdr);

        ed.setHint(hint);
        ed.setHintTextColor(DIM);
        ed.setTextColor(TXT);
        ed.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        ed.setSingleLine(true);
        ed.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable ebg = new GradientDrawable();
        ebg.setColor(ufukOn ? CARD : 0xFF0E121A);
        ebg.setCornerRadius(dp(12));
        ebg.setStroke(1, LINE);
        ed.setBackground(ebg);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, -2);
        elp.topMargin = dp(12);
        elp.bottomMargin = dp(12);
        card.addView(ed, elp);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);

        TextView saveBtn = pill("Adresi Ara & Kaydet", ufukOn ? ACC : GOLDc, ufukOn ? 0xFFFFFFFF : 0xFF0A0C10);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resolveAndSave(key, title, ed.getText().toString().trim());
            }
        });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, -2, 1f);
        b1.rightMargin = dp(10);
        btns.addView(saveBtn, b1);

        TextView gpsBtn = pill("Mevcut GPS'i Kaydet", ufukOn ? CARD : 0xFF1E293B, TXT);
        gpsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveCurrentGps(key, title);
            }
        });
        btns.addView(gpsBtn, new LinearLayout.LayoutParams(0, -2, 1f));

        card.addView(btns);
        return card;
    }

    private TextView pill(String label, int bgCol, int txtCol) {
        TextView v = new TextView(this);
        v.setText(label);
        v.setTextColor(txtCol);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(bgCol);
        g.setCornerRadius(dp(12));
        v.setBackground(g);
        return v;
    }

    private void refreshLabels() {
        String ev = prefs.getString("place_ev", Places.HOME_LL);
        String is = prefs.getString("place_is", Places.WORK_LL);
        if (ufukOn) {
            homeCurV.setText("kayıtlı · " + ev);
            workCurV.setText("kayıtlı · " + is);
            return;
        }
        homeCurV.setText("Kayıtlı: " + ev);
        workCurV.setText("Kayıtlı: " + is);
    }

    private void saveCurrentGps(String key, String label) {
        Location loc = Drive.get(this).loc;
        if (loc == null) {
            statusV.setTextColor(ufukOn ? Ufuk.RED : 0xFFF87171);
            statusV.setText("GPS konumu henüz hazır değil.");
            Toast.makeText(this, "GPS konumu bekleniyor", Toast.LENGTH_SHORT).show();
            return;
        }
        String ll = String.format(Locale.US, "%.6f,%.6f", loc.getLatitude(), loc.getLongitude());
        prefs.edit().putString(key, ll).apply();
        refreshLabels();
        statusV.setTextColor(ufukOn ? Ufuk.GREEN : 0xFF4ADE80);
        statusV.setText(label + " GPS'ten kaydedildi: " + ll);
        Toast.makeText(this, label + " kaydedildi", Toast.LENGTH_SHORT).show();
    }

    private void resolveAndSave(final String key, final String label, final String query) {
        if (query.isEmpty()) {
            Toast.makeText(this, "Adres veya koordinat yazın", Toast.LENGTH_SHORT).show();
            return;
        }
        statusV.setTextColor(ACC);
        statusV.setText("Aranıyor: " + query + "…");
        Location loc = Drive.get(this).loc;
        final double refLat = loc != null ? loc.getLatitude() : 48.137;
        final double refLon = loc != null ? loc.getLongitude() : 11.575;

        Bg.run(new Runnable() {
            @Override
            public void run() {
                if (ixCache == null) {
                    try {
                        File f = NereyeActivity.findFile(MyAddressActivity.this);
                        if (f != null) ixCache = new AddressIndex(f);
                    } catch (Throwable ignored) {
                    }
                }
                final AddressIndex.Hit hit = OnlineSearch.resolveDestination(query, ixCache, refLat, refLon);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) return;
                        if (hit == null) {
                            statusV.setTextColor(ufukOn ? Ufuk.RED : 0xFFF87171);
                            statusV.setText("Adres bulunamadı: " + query);
                            return;
                        }
                        String ll = String.format(Locale.US, "%.6f,%.6f", hit.lat, hit.lon);
                        prefs.edit().putString(key, ll).apply();
                        refreshLabels();
                        statusV.setTextColor(ufukOn ? Ufuk.GREEN : 0xFF4ADE80);
                        statusV.setText(label + " kaydedildi: " + hit.title + " (" + ll + ")");
                        Toast.makeText(MyAddressActivity.this, label + " güncellendi", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }
}
