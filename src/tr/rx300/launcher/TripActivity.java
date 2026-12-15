package tr.rx300.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Yol Bilgisayarı (Trip Computer): Anlık sürüş, Bugün, Ay başından beri (aylık) ve Toplam istatistikler.
 */
public class TripActivity extends Activity implements Drive.Listener {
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

    private TextView tripKmV, tripDurV, tripAvgV, tripMaxV;
    private TextView dayKmV, dayDurV, dayAvgV;
    private TextView monthKmV, monthDurV, monthAvgV, monthMaxV, monthFuelV, monthTitleV;
    private TextView totalKmV, totalDurV, prevMonthV;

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

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(MainActivity.background(this));
        root.setPadding(dp(28), dp(16), dp(28), dp(16));

        // Üst başlık
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("‹  Yol Bilgisayarı");
        back.setTextColor(GOLDc);
        back.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        back.setTypeface(MainActivity.light());
        if (ufukOn) Ufuk.styleBack(back, "Yol Bilgisayarı");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView resetTrip = pillBtn("Sürüşü Sıfırla");
        resetTrip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Drive d = Drive.get(TripActivity.this);
                d.tripDist = 0;
                d.movingMs = 0;
                d.maxKmh = 0;
                refresh(d);
            }
        });
        top.addView(resetTrip);

        TextView resetMonth = pillBtn("Aylığı Sıfırla");
        LinearLayout.LayoutParams rmLp = new LinearLayout.LayoutParams(-2, -2);
        rmLp.leftMargin = dp(10);
        resetMonth.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                UfukDialog.style(new AlertDialog.Builder(TripActivity.this)
                        .setTitle("Aylık Sayacı Sıfırla")
                        .setMessage("Bu ayın toplam km ve sürüş verisi sıfırlansın mı?")
                        .setPositiveButton("Sıfırla", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                TripStats.resetMonth(TripActivity.this);
                                refresh(Drive.get(TripActivity.this));
                            }
                        })
                        .setNegativeButton("İptal", null)
                        .show());
            }
        });
        top.addView(resetMonth, rmLp);
        root.addView(top);

        // Orta satır: 3 ana kart
        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cardsLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        cardsLp.topMargin = dp(14);
        cardsLp.bottomMargin = dp(12);

        // 1. Kart: Bu Sürüş
        LinearLayout c1 = card();
        c1.addView(cardHeader("BU SÜRÜŞ", ACC));
        tripKmV = bigVal(ACC);
        c1.addView(tripKmV);
        tripDurV = subRow(c1, "Süre");
        tripAvgV = subRow(c1, "Ort. Hız");
        tripMaxV = subRow(c1, "Maks. Hız");
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, -1, 1f);
        lp1.rightMargin = dp(12);
        cards.addView(c1, lp1);

        // 2. Kart: Ay Başından Beri (Öne Çıkan)
        LinearLayout c2 = card();
        monthTitleV = cardHeader("BU AY (AY BAŞINDAN BERİ)", GOLDc);
        c2.addView(monthTitleV);
        monthKmV = bigVal(GOLDc);
        c2.addView(monthKmV);
        monthDurV = subRow(c2, "Toplam Süre");
        monthAvgV = subRow(c2, "Ort. Hız");
        monthMaxV = subRow(c2, "En Yüksek Hız");
        monthFuelV = subRow(c2, "Tahmini Yakıt (~11.5 L)");
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, -1, 1.15f);
        lp2.rightMargin = dp(12);
        cards.addView(c2, lp2);

        // 3. Kart: Bugün & Genel Toplam
        LinearLayout c3 = card();
        c3.addView(cardHeader("BUGÜN", 0xFF4ADE80));
        dayKmV = bigVal(0xFF4ADE80);
        c3.addView(dayKmV);
        dayDurV = subRow(c3, "Bugün Süre");
        dayAvgV = subRow(c3, "Bugün Ort.");
        totalKmV = subRow(c3, "Genel Toplam");
        totalDurV = subRow(c3, "Toplam Süre");
        prevMonthV = subRow(c3, "Geçen Ay");
        cards.addView(c3, new LinearLayout.LayoutParams(0, -1, 1f));

        root.addView(cards, cardsLp);
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.apply(this);
        Drive d = Drive.get(this);
        d.add(this);
        refresh(d);
    }

    @Override
    protected void onPause() {
        super.onPause();
        Drive.get(this).remove(this);
    }

    @Override
    public void onDrive(Drive d) {
        refresh(d);
    }

    private void refresh(Drive d) {
        double tKm = d.tripDist / 1000.0;
        tripKmV.setText(fmtKm(tKm));
        tripDurV.setText(fmtDur(d.movingMs));
        tripAvgV.setText(fmtAvg(tKm, d.movingMs));
        tripMaxV.setText(Math.round(d.maxKmh) + " km/h");

        double mKm = TripStats.monthKm(this);
        long mMs = TripStats.monthMs(this);
        monthTitleV.setText("BU AY (" + TripStats.monthLabel(this) + ")");
        monthKmV.setText(fmtKm(mKm));
        monthDurV.setText(fmtDur(mMs));
        monthAvgV.setText(fmtAvg(mKm, mMs));
        monthMaxV.setText(Math.round(TripStats.monthMax(this)) + " km/h");
        monthFuelV.setText(String.format(Locale.GERMANY, "%.1f L", mKm * 0.115));

        double dKm = TripStats.dayKm(this);
        long dMs = TripStats.dayMs(this);
        dayKmV.setText(fmtKm(dKm));
        dayDurV.setText(fmtDur(dMs));
        dayAvgV.setText(fmtAvg(dKm, dMs));

        totalKmV.setText(fmtKm(TripStats.totalKm(this)));
        totalDurV.setText(fmtDur(TripStats.totalMs(this)));
        String pm = TripStats.prevMonthLabel(this);
        prevMonthV.setText(pm.isEmpty() ? "—" : pm + ": " + fmtKm(TripStats.prevMonthKm(this)));
    }

    private static String fmtKm(double km) {
        return km < 100 ? String.format(Locale.GERMANY, "%.1f km", km) : Math.round(km) + " km";
    }

    private static String fmtDur(long ms) {
        long min = ms / 60000L;
        if (min < 60) return min + " dk";
        return (min / 60) + " sa " + (min % 60) + " dk";
    }

    private static String fmtAvg(double km, long ms) {
        if (ms < 10000L || km < 0.05) return "0 km/h";
        return Math.round(km / (ms / 3600000.0)) + " km/h";
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(18));
        bg.setStroke(1, LINE);
        l.setBackground(bg);
        l.setPadding(dp(20), dp(16), dp(20), dp(16));
        return l;
    }

    private TextView cardHeader(String s, int col) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(col);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setTypeface(UfukFont.semi());
        t.setLetterSpacing(0.08f);
        return t;
    }

    private TextView bigVal(int col) {
        TextView t = new TextView(this);
        t.setTextColor(col);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 38);
        t.setTypeface(UfukFont.semi());
        t.setPadding(0, dp(6), 0, dp(12));
        return t;
    }

    private TextView subRow(LinearLayout parent, String label) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(6), 0, dp(6));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(DIM);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = new TextView(this);
        v.setText("—");
        v.setTextColor(TXT);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        v.setTypeface(UfukFont.semi());
        row.addView(v);
        parent.addView(row);
        return v;
    }

    private TextView pillBtn(String txt) {
        TextView t = new TextView(this);
        t.setText(txt);
        t.setTextColor(TXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(12));
        bg.setStroke(1, LINE);
        t.setBackground(bg);
        return t;
    }
}
