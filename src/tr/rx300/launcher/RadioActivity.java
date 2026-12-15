package tr.rx300.launcher;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Hafif Dünya Radyoları ekranı (Radio-Browser API + arka planda RadioService).
 */
public class RadioActivity extends Activity implements RadioService.Listener {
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
    private final List<RadioApi.Station> stations = new ArrayList<>();
    private final Set<String> favIds = new HashSet<>();

    private EditText searchBox;
    private TextView statusV, nowNameV, nowSubV, playPauseV;
    private StationAdapter adapter;
    private SharedPreferences prefs;
    private int reqSeq;

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    static RadioActivity current;

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        super.onDestroy();
    }

    /** Tanıtım: sekmeyi seç, liste gelince sıradaki istasyonu çal. */
    void demoPick(int tabIndex, final int station) {
        selectTab(tabIndex);
        final long t0 = android.os.SystemClock.uptimeMillis();
        final android.os.Handler h = new android.os.Handler();
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isFinishing()) return;
                if (stations.size() > station) {
                    RadioApi.Station st = stations.get(station);
                    RadioService.play(RadioActivity.this, st.name, st.sub, st.url);
                    refresh();
                } else if (android.os.SystemClock.uptimeMillis() - t0 < 8000) h.postDelayed(this, 300);
            }
        }, 2200);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        current = this;
        ufukColors();
        Ui.apply(this);
        getWindow().setStatusBarColor(BGc);
        getWindow().setNavigationBarColor(BGc);
        prefs = getSharedPreferences("rx_radio", MODE_PRIVATE);
        loadFavIds();
        if (ufukOn) {
            // görünmeyen durum alanları (mevcut kod bunlara yazar; ufuk görünümü buradan okur)
            statusV = new TextView(this);
            nowNameV = new TextView(this);
            nowSubV = new TextView(this);
            playPauseV = new TextView(this);
            searchBox = new EditText(this);
            adapter = new StationAdapter();
            uv = new UfukRadio();
            Ufuk.Pal pl = Ufuk.pal(this);
            getWindow().setStatusBarColor(pl.skyTop);
            getWindow().setNavigationBarColor(pl.dark ? pl.ground : pl.skyBot);
            setContentView(uv);
            onRadioState();
            if (!favIds.isEmpty()) {
                tab = 0;
                showFavorites();
            } else {
                tab = 1;
                fetchStations("", "TR", "");
            }
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(MainActivity.background(this));
        root.setPadding(dp(24), dp(14), dp(24), dp(12));

        // Üst: Geri + Arama
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("‹  Radyo");
        back.setTextColor(GOLDc);
        back.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25);
        back.setTypeface(MainActivity.light());
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back, new LinearLayout.LayoutParams(-2, -2));

        searchBox = new EditText(this);
        searchBox.setHint("İstasyon ara (ör. Kral, Bayern 3, Lofi)");
        searchBox.setHintTextColor(DIM);
        searchBox.setTextColor(TXT);
        searchBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        searchBox.setSingleLine(true);
        searchBox.setPadding(dp(18), dp(12), dp(18), dp(12));
        GradientDrawable sb = new GradientDrawable();
        sb.setColor(CARD);
        sb.setCornerRadius(dp(12));
        sb.setStroke(1, LINE);
        searchBox.setBackground(sb);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, -2, 1f);
        sLp.leftMargin = dp(16);
        sLp.rightMargin = dp(10);
        top.addView(searchBox, sLp);

        TextView go = pill("Ara", ufukOn ? ACC : GOLDc, ufukOn ? 0xFFFFFFFF : 0xFF0A0C10);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                fetchStations(searchBox.getText().toString(), "", "");
            }
        });
        top.addView(go);
        root.addView(top);

        // Kategori / Ülke Butonları
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(-1, -2);
        chLp.topMargin = dp(10);
        chLp.bottomMargin = dp(6);
        addChip(chips, "♥ Favoriler", new Runnable() { public void run() { showFavorites(); } });
        addChip(chips, "Türkiye", new Runnable() { public void run() { fetchStations("", "TR", ""); } });
        addChip(chips, "Almanya", new Runnable() { public void run() { fetchStations("", "DE", ""); } });
        addChip(chips, "Ukrayna", new Runnable() { public void run() { fetchStations("", "UA", ""); } });
        addChip(chips, "Road", new Runnable() { public void run() { fetchStations("", "", "road"); } });
        addChip(chips, "Rock", new Runnable() { public void run() { fetchStations("", "", "rock"); } });
        root.addView(chips, chLp);

        statusV = new TextView(this);
        statusV.setTextColor(DIM);
        statusV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusV.setPadding(dp(4), dp(2), 0, dp(6));
        root.addView(statusV);

        ListView lv = new ListView(this);
        lv.setDividerHeight(dp(6));
        lv.setDivider(new android.graphics.drawable.ColorDrawable(0));
        adapter = new StationAdapter();
        lv.setAdapter(adapter);
        root.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Alt: Şimdi Çalıyor
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable bb = new GradientDrawable();
        bb.setColor(CARD);
        bb.setCornerRadius(dp(14));
        bb.setStroke(1, LINE);
        bar.setBackground(bb);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, -2);
        bLp.topMargin = dp(8);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        nowNameV = new TextView(this);
        nowNameV.setTextColor(TXT);
        nowNameV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        nowNameV.setTypeface(UfukFont.semi());
        nowNameV.setSingleLine(true);
        nowNameV.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(nowNameV);

        nowSubV = new TextView(this);
        nowSubV.setTextColor(DIM);
        nowSubV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        nowSubV.setSingleLine(true);
        info.addView(nowSubV);
        bar.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        playPauseV = pill("▶", 0xFF1DB954, 0xFF0A0C10);
        playPauseV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        playPauseV.setGravity(Gravity.CENTER);
        playPauseV.setMinWidth(dp(92));
        playPauseV.setMinHeight(dp(58));
        playPauseV.setPadding(dp(24), dp(12), dp(24), dp(12));
        playPauseV.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                RadioService.toggle(RadioActivity.this);
            }
        });
        bar.addView(playPauseV);

        TextView stopBtn = pill("■", ufukOn ? CARD : 0xFF242C3D, TXT);
        stopBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        stopBtn.setGravity(Gravity.CENTER);
        stopBtn.setMinWidth(dp(74));
        stopBtn.setMinHeight(dp(58));
        stopBtn.setPadding(dp(20), dp(12), dp(20), dp(12));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(-2, -2);
        stLp.leftMargin = dp(10);
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                RadioService.stop(RadioActivity.this);
            }
        });
        bar.addView(stopBtn, stLp);
        root.addView(bar, bLp);

        setContentView(root);
        onRadioState();

        if (!favIds.isEmpty()) showFavorites();
        else fetchStations("", "TR", "");
    }

    @Override
    protected void onResume() {
        super.onResume();
        RadioService.listener = this;
        onRadioState();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (RadioService.listener == this) RadioService.listener = null;
    }

    @Override
    public void onRadioState() {
        if (nowNameV == null) return;
        nowNameV.setText(RadioService.curName.isEmpty() ? "Radyo seçin" : RadioService.curName);
        if (RadioService.loading) nowSubV.setText("Bağlanıyor…");
        else if (!RadioService.lastError.isEmpty()) nowSubV.setText(RadioService.lastError);
        else nowSubV.setText(RadioService.curSub.isEmpty() ? "Hazır" : RadioService.curSub);
        playPauseV.setText(RadioService.playing ? "⏸" : "▶");
        if (uv != null) uv.invalidate();
    }

    // ---------------------------------------------------------------- Ufuk tasarımı
    private UfukRadio uv;
    private int tab;                 // 0 favoriler, 1 Türkiye, 2 Almanya, 3 Ukrayna, 4 Road, 5 Rock, 6 Ara
    private float scroll;

    private void refresh() {
        if (uv != null) uv.invalidate();
    }

    /**
     * Ufuk radyo: gökyüzünde çalan istasyon büyük ve ince, sağda ince halka oynat/duraklat ve durdur;
     * ufuk çizgisinden ses çubukları yükselir (çalarken canlı); altında sekmeler ve iki sütun istasyon listesi
     * (sürükleyerek kayar, kalp: favori).
     */
    private final class UfukRadio extends View {
        private final UfukArt ua = new UfukArt();
        private final android.graphics.RectF r = new android.graphics.RectF();
        private final android.graphics.Path heart = new android.graphics.Path();
        private final String[] tabs = {"Favoriler", "Türkiye", "Almanya", "Ukrayna", "Road", "Rock", "Ara"};
        private final float[] tabX = new float[tabs.length + 1];
        private float u = 1, ox, oy, downX, downY, downScroll;
        private boolean dragging;
        private static final float HZ = 300, LIST_TOP = 396, ROW = 66;

        UfukRadio() {
            super(RadioActivity.this);
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0) return;
            u = Math.min(w / 1280f, h / 720f);
            ox = (w - 1280 * u) / 2f;
            oy = (h - 720 * u) / 2f;
            float hz = oy + HZ * u;
            ua.prepare(getContext(), w, h, hz, 0);
            Ufuk.Pal pl = ua.pal;
            ua.sky(c, w, h, hz);
            android.graphics.Paint p = ua.p;
            long now = android.os.SystemClock.uptimeMillis();
            boolean on = RadioService.playing;
            // ufuktan yükselen ses çubukları
            int n = 64;
            for (int i = 0; i < n; i++) {
                float x = (i + 0.5f) * w / n;
                double env = Math.exp(-Math.pow((x - w / 2f) / (w * 0.32f), 2));
                float a = on ? (float) (0.25 + 0.75 * Math.abs(Math.sin(now / 260.0 + i * 0.7) * Math.sin(now / 610.0 + i * 0.23))) : 0.08f;
                float bh = (float) (env * a * 120 * u);
                p.setColor(Ufuk.alpha(pl.acc, (int) (40 + 110 * env)));
                r.set(x - w / n * 0.28f, hz - bh, x + w / n * 0.28f, hz);
                c.drawRoundRect(r, 2 * u, 2 * u, p);
            }
            c.save();
            c.translate(ox, oy);
            ua.back(c, "Radyo", u);
            // çalan
            String name = RadioService.curName.isEmpty() ? "Radyo seçin" : RadioService.curName;
            ua.text(c, ua.fit(name, 760 * u, 60 * u, ua.thin), 80 * u, 150 * u, 60 * u, ua.thin, pl.txt, android.graphics.Paint.Align.LEFT);
            String sub = RadioService.loading ? "Bağlanıyor…" : !RadioService.lastError.isEmpty() ? RadioService.lastError
                    : RadioService.curSub.isEmpty() ? "Listeden bir istasyona dokun" : RadioService.curSub;
            ua.text(c, ua.fit(sub, 760 * u, 20 * u, ua.light), 82 * u, 188 * u, 20 * u, ua.light, pl.dim, android.graphics.Paint.Align.LEFT);
            if (on) {
                float pulse = 0.5f + 0.5f * (float) Math.sin(now / 300.0);
                p.setColor(Ufuk.alpha(Ufuk.RED, (int) (120 + 135 * pulse)));
                c.drawCircle(88 * u, 222 * u, 5 * u, p);
                ua.text(c, "CANLI", 102 * u, 228 * u, 14 * u, ua.med, Ufuk.RED, android.graphics.Paint.Align.LEFT);
            }
            // oynat / durdur
            float cx = 1060 * u, cy = 160 * u;
            ua.stroke(pl.acc, 1.6f * u);
            c.drawCircle(cx, cy, 52 * u, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(Ufuk.alpha(pl.acc, 0x18));
            c.drawCircle(cx, cy, 52 * u, p);
            p.setColor(pl.txt);
            if (on) {
                c.drawRect(cx - 13 * u, cy - 18 * u, cx - 5 * u, cy + 18 * u, p);
                c.drawRect(cx + 5 * u, cy - 18 * u, cx + 13 * u, cy + 18 * u, p);
            } else {
                heart.rewind();
                heart.moveTo(cx - 11 * u, cy - 20 * u);
                heart.lineTo(cx + 19 * u, cy);
                heart.lineTo(cx - 11 * u, cy + 20 * u);
                heart.close();
                c.drawPath(heart, p);
            }
            float sx = 1180 * u;
            ua.stroke(pl.line, 1.4f * u);
            c.drawCircle(sx, cy, 32 * u, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(pl.dim);
            c.drawRect(sx - 9 * u, cy - 9 * u, sx + 9 * u, cy + 9 * u, p);
            // sekmeler
            float tx = 80 * u;
            for (int i = 0; i < tabs.length; i++) {
                boolean sel = tab == i;
                android.graphics.Typeface tf = sel ? ua.med : ua.light;
                float tw = ua.width(tabs[i], 20 * u, tf);
                tabX[i] = tx;
                ua.text(c, tabs[i], tx, 352 * u, 20 * u, tf, sel ? pl.txt : pl.dim, android.graphics.Paint.Align.LEFT);
                if (sel) {
                    p.setColor(pl.acc);
                    c.drawRect(tx, 361 * u, tx + tw, 363 * u, p);
                }
                tx += tw + 40 * u;
            }
            tabX[tabs.length] = tx;
            ua.text(c, statusV.getText().toString(), 1200 * u, 352 * u, 14 * u, ua.light, pl.faint, android.graphics.Paint.Align.RIGHT);
            // liste: iki sütun
            c.save();
            c.clipRect(0, LIST_TOP * u, 1280 * u, 720 * u);
            int cnt = stations.size();
            float colW = 540 * u;
            for (int i = 0; i < cnt; i++) {
                int row = i / 2, col = i % 2;
                float y = LIST_TOP * u + row * ROW * u - scroll;
                if (y > 720 * u || y + ROW * u < LIST_TOP * u) continue;
                float x = 80 * u + col * (colW + 40 * u);
                RadioApi.Station st = stations.get(i);
                boolean cur = st.url.equals(RadioService.curUrl);
                ua.text(c, ua.fit(st.name, colW - 70 * u, 21 * u, cur ? ua.med : ua.reg), x, y + 30 * u, 21 * u, cur ? ua.med : ua.reg, cur ? pl.acc : pl.txt, android.graphics.Paint.Align.LEFT);
                ua.text(c, ua.fit(st.sub, colW - 70 * u, 13 * u, ua.light), x, y + 52 * u, 13 * u, ua.light, pl.dim, android.graphics.Paint.Align.LEFT);
                boolean fav = favIds.contains(st.id);
                drawHeart(c, x + colW - 22 * u, y + 34 * u, 11 * u, fav ? 0xFFF43F5E : pl.faint, fav);
                p.setColor(pl.line);
                c.drawRect(x, y + ROW * u - 1, x + colW, y + ROW * u, p);
            }
            if (cnt == 0) ua.text(c, tab == 0 ? "Henüz favori yok · kalbe dokunarak ekle" : "Liste boş", 640 * u, 470 * u, 18 * u, ua.light, pl.dim, android.graphics.Paint.Align.CENTER);
            c.restore();
            c.restore();
            if (on) postInvalidateDelayed(60);
        }

        private void drawHeart(android.graphics.Canvas c, float x, float y, float s, int col, boolean fill) {
            heart.rewind();
            heart.moveTo(x, y + s * 0.9f);
            heart.cubicTo(x - s * 1.6f, y - s * 0.2f, x - s * 0.8f, y - s * 1.3f, x, y - s * 0.45f);
            heart.cubicTo(x + s * 0.8f, y - s * 1.3f, x + s * 1.6f, y - s * 0.2f, x, y + s * 0.9f);
            heart.close();
            if (fill) {
                ua.p.setStyle(android.graphics.Paint.Style.FILL);
                ua.p.setColor(col);
            } else ua.stroke(col, 1.6f * u);
            c.drawPath(heart, ua.p);
            ua.p.setStyle(android.graphics.Paint.Style.FILL);
        }

        private float maxScroll() {
            int rows = (stations.size() + 1) / 2;
            return Math.max(0, rows * ROW * u - (720 - LIST_TOP) * u + 20 * u);
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            float x = (e.getX() - ox) / u, y = (e.getY() - oy) / u;
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    downX = x;
                    downY = y;
                    downScroll = scroll;
                    dragging = false;
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (downY > LIST_TOP && Math.abs(y - downY) > 8) dragging = true;
                    if (dragging) {
                        scroll = Math.max(0, Math.min(maxScroll(), downScroll - (y - downY) * u));
                        invalidate();
                    }
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                    if (dragging) return true;
                    tap(x, y);
                    return true;
            }
            return true;
        }

        private void tap(float x, float y) {
            if (x < 300 && y < 80) {
                finish();
                return;
            }
            if (Math.hypot(x - 1060, y - 160) < 64) {
                if (RadioService.curUrl.isEmpty() && !stations.isEmpty()) {
                    RadioApi.Station st = stations.get(0);
                    RadioService.play(RadioActivity.this, st.name, st.sub, st.url);
                } else RadioService.toggle(RadioActivity.this);
                return;
            }
            if (Math.hypot(x - 1180, y - 160) < 42) {
                RadioService.stop(RadioActivity.this);
                return;
            }
            if (y > 320 && y < 380) {
                for (int i = 0; i < tabs.length; i++) {
                    if (x >= tabX[i] / u - 10 && x < tabX[i + 1] / u - 20) {
                        selectTab(i);
                        return;
                    }
                }
                return;
            }
            if (y >= LIST_TOP) {
                float ly = y - LIST_TOP + scroll / u;
                int row = (int) (ly / ROW);
                int col = x < 80 + 540 + 20 ? 0 : 1;
                int i = row * 2 + col;
                if (i < 0 || i >= stations.size()) return;
                RadioApi.Station st = stations.get(i);
                float colX = 80 + col * (540 + 40);
                if (x > colX + 540 - 60) toggleFav(st);
                else RadioService.play(RadioActivity.this, st.name, st.sub, st.url);
                invalidate();
            }
        }
    }

    private void selectTab(int i) {
        tab = i;
        scroll = 0;
        switch (i) {
            case 0: showFavorites(); break;
            case 1: fetchStations("", "TR", ""); break;
            case 2: fetchStations("", "DE", ""); break;
            case 3: fetchStations("", "UA", ""); break;
            case 4: fetchStations("", "", "road"); break;
            case 5: fetchStations("", "", "rock"); break;
            case 6: {
                final EditText ed = new EditText(this);
                ed.setHint("İstasyon adı (ör. Kral, Bayern 3, Lofi)");
                ed.setSingleLine(true);
                UfukDialog.style(new android.app.AlertDialog.Builder(this)
                        .setTitle("İstasyon ara")
                        .setView(ed)
                        .setPositiveButton("Ara", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int w) {
                                fetchStations(ed.getText().toString().trim(), "", "");
                            }
                        })
                        .setNegativeButton("İptal", null)
                        .show());
                break;
            }
        }
        refresh();
    }

    private void addChip(LinearLayout parent, String label, final Runnable action) {
        TextView t = pill(label, CARD, TXT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(8);
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });
        parent.addView(t, lp);
    }

    private TextView pill(String txt, int bgCol, int fgCol) {
        TextView t = new TextView(this);
        t.setText(txt);
        t.setTextColor(fgCol);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setTypeface(UfukFont.semi());
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgCol);
        bg.setCornerRadius(dp(10));
        bg.setStroke(1, LINE);
        t.setBackground(bg);
        return t;
    }

    private void fetchStations(final String q, final String cc, final String tag) {
        final int seq = ++reqSeq;
        statusV.setText("İstasyonlar yükleniyor…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<RadioApi.Station> res = RadioApi.search(q, cc, tag);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (seq != reqSeq || isFinishing()) return;
                        stations.clear();
                        stations.addAll(res);
                        adapter.notifyDataSetChanged();
                        statusV.setText(res.isEmpty() ? "Sonuç yok (internet bağlantısını kontrol et)" : res.size() + " istasyon listelendi");
                        refresh();
                    }
                });
            }
        }, "radio-search").start();
    }

    private void showFavorites() {
        List<RadioApi.Station> favs = loadFavStations();
        stations.clear();
        stations.addAll(favs);
        adapter.notifyDataSetChanged();
        statusV.setText(favs.isEmpty() ? "Henüz favori yok — ♥ basarak ekle" : favs.size() + " favori istasyon");
        refresh();
    }

    private void toggleFav(RadioApi.Station s) {
        List<RadioApi.Station> favs = loadFavStations();
        boolean removed = false;
        for (int i = favs.size() - 1; i >= 0; i--) {
            if (favs.get(i).id.equals(s.id)) {
                favs.remove(i);
                removed = true;
            }
        }
        if (!removed) favs.add(0, s);
        saveFavStations(favs);
        loadFavIds();
        adapter.notifyDataSetChanged();
        refresh();
    }

    private void loadFavIds() {
        favIds.clear();
        for (RadioApi.Station s : loadFavStations()) favIds.add(s.id);
    }

    private List<RadioApi.Station> loadFavStations() {
        ArrayList<RadioApi.Station> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("favs", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new RadioApi.Station(o.getString("id"), o.getString("name"), o.optString("sub", ""), o.getString("url")));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void saveFavStations(List<RadioApi.Station> list) {
        try {
            JSONArray arr = new JSONArray();
            for (RadioApi.Station s : list) {
                arr.put(new JSONObject().put("id", s.id).put("name", s.name).put("sub", s.sub).put("url", s.url));
            }
            prefs.edit().putString("favs", arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private final class StationAdapter extends BaseAdapter {
        @Override public int getCount() { return stations.size(); }
        @Override public Object getItem(int i) { return stations.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            LinearLayout row;
            TextView t, sub, fav;
            if (cv instanceof LinearLayout && cv.getTag() instanceof TextView[]) {
                row = (LinearLayout) cv;
                TextView[] views = (TextView[]) cv.getTag();
                t = views[0];
                sub = views[1];
                fav = views[2];
            } else {
                row = new LinearLayout(RadioActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(20), dp(14), dp(18), dp(14));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(CARD);
                bg.setCornerRadius(dp(14));
                bg.setStroke(1, LINE);
                row.setBackground(bg);

                LinearLayout col = new LinearLayout(RadioActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);

                t = new TextView(RadioActivity.this);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
                t.setTypeface(UfukFont.semi());
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(t);

                sub = new TextView(RadioActivity.this);
                sub.setTextColor(DIM);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                sub.setSingleLine(true);
                sub.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(sub);

                row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
                fav = pill("♡", Color.TRANSPARENT, DIM);
                fav.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
                fav.setGravity(Gravity.CENTER);
                fav.setMinWidth(dp(64));
                fav.setMinHeight(dp(52));
                fav.setPadding(dp(14), dp(8), dp(14), dp(8));
                row.addView(fav);
                row.setTag(new TextView[]{t, sub, fav});
            }

            final RadioApi.Station st = stations.get(pos);
            ((View) t.getParent()).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    RadioService.play(RadioActivity.this, st.name, st.sub, st.url);
                }
            });
            t.setText(st.name);
            t.setTextColor(st.url.equals(RadioService.curUrl) ? ACC : TXT);
            sub.setText(st.sub);

            boolean isFav = favIds.contains(st.id);
            fav.setText(isFav ? "♥" : "♡");
            fav.setTextColor(isFav ? 0xFFFB7185 : DIM);
            if (fav.getBackground() instanceof GradientDrawable) {
                ((GradientDrawable) fav.getBackground()).setColor(isFav ? (ufukOn ? CARD : 0xFF2B1820) : Color.TRANSPARENT);
            }
            fav.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toggleFav(st);
                }
            });
            return row;
        }
    }
}
