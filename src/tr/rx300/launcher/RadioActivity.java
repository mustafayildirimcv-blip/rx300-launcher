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

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ufukColors();
        Ui.apply(this);
        getWindow().setStatusBarColor(BGc);
        getWindow().setNavigationBarColor(BGc);
        prefs = getSharedPreferences("rx_radio", MODE_PRIVATE);
        loadFavIds();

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
        nowNameV.setTypeface(Typeface.DEFAULT_BOLD);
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
        t.setTypeface(Typeface.DEFAULT_BOLD);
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
                t.setTypeface(Typeface.DEFAULT_BOLD);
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
