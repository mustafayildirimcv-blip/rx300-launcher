package tr.rx300.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

public class AppsActivity extends Activity {

    private List<Apps.App> apps;

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.apply(this);   // ekran boyutuna göre ölçek (tasarım 1280×720)
        getWindow().setStatusBarColor(MainActivity.BG);
        getWindow().setNavigationBarColor(MainActivity.BG);
        apps = Apps.load(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(MainActivity.background(this));
        root.setPadding(dp(40), dp(20), dp(40), dp(16));

        TextView title = new TextView(this);
        title.setText("‹  Uygulamalar");
        title.setTextColor(MainActivity.GOLD);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(MainActivity.light());
        title.setLetterSpacing(0.08f);
        title.setPadding(dp(4), dp(4), 0, dp(16));
        title.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        root.addView(title);

        GridView grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setHorizontalSpacing(dp(12));
        grid.setVerticalSpacing(dp(12));
        grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        grid.setAdapter(new BaseAdapter() {
            // ilk üç kutu: launcher'ın kendi sayfaları (Benzin, GPS durumu, Performans)
            public int getCount() { return apps.size() + 3; }
            public Object getItem(int p) { return p < 3 ? null : apps.get(p - 3); }
            public long getItemId(int p) { return p; }
            public View getView(int p, View cv, ViewGroup parent) {
                TextView t = cv instanceof TextView ? (TextView) cv : newItem();
                t.setText(p == 0 ? "Benzin" : p == 1 ? "GPS durumu" : p == 2 ? "Performans" : apps.get(p - 3).label);
                return t;
            }
        });
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> a, View v, int p, long id) {
                if (p < 3) {
                    Class<?> cls = p == 0 ? FuelActivity.class : p == 1 ? GpsActivity.class : PerfActivity.class;
                    startActivity(new Intent(AppsActivity.this, cls));
                    finish();
                    return;
                }
                ResolveInfo r = apps.get(p - 3).info;
                Intent i = new Intent(Intent.ACTION_MAIN);
                i.addCategory(Intent.CATEGORY_LAUNCHER);
                i.setComponent(new ComponentName(r.activityInfo.packageName, r.activityInfo.name));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                try {
                    startActivity(i, Apps.fullscreen());
                    finish();
                } catch (Exception ignored) {
                    RxLog.w(ignored);
                }
            }
        });
        root.addView(grid, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(LeftBar.wrap(this, root, LeftBar.APPS));
    }

    private TextView newItem() {
        TextView t = new TextView(this);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(MainActivity.TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        t.setTypeface(MainActivity.light());
        t.setSingleLine(true);
        t.setPadding(dp(10), 0, dp(10), 0);
        t.setMinHeight(dp(74));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, bg(MainActivity.TILE_PRESSED, MainActivity.GOLD));
        s.addState(new int[]{}, bg(MainActivity.TILE, 0xFF2C2F35));
        t.setBackground(s);
        return t;
    }

    private GradientDrawable bg(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(12));
        g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }
}
