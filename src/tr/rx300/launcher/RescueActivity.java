package tr.rx300.launcher;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

public class RescueActivity extends Activity {

    private TextView status;

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.apply(this);   // ekran boyutuna göre ölçek (tasarım 1280×720)
        getWindow().setStatusBarColor(MainActivity.BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(40), dp(20), dp(40), dp(20));

        TextView title = text("Kurtarma / Tanı", 24, MainActivity.GOLD);
        col.addView(title);

        status = text("", 16, MainActivity.TEXT);
        status.setPadding(0, dp(12), 0, dp(12));
        status.setTypeface(Typeface.MONOSPACE);
        col.addView(status);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(button("1. Ekran ayarları", new Intent(Settings.ACTION_DISPLAY_SETTINGS)), lp());
        row.addView(button("2. Geliştirici seçenekleri", new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)), lp());
        Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:com.android.launcher"));
        row.addView(button("3. Eski launcher bilgisi", info), lp());
        col.addView(row);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        TextView night = button("4. Gece modunu kapat", null);
        night.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    UiModeManager um = (UiModeManager) getSystemService(UI_MODE_SERVICE);
                    um.setNightMode(UiModeManager.MODE_NIGHT_NO);
                    UfukToast.makeText(RescueActivity.this, "Denendi", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    UfukToast.makeText(RescueActivity.this, "Hata: " + t, Toast.LENGTH_LONG).show();
                }
                refresh();
            }
        });
        row2.addView(night, lp());
        row2.addView(button("5. Erişilebilirlik", new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)), lp());
        row2.addView(button("6. Uygulamalar listesi", new Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS)), lp());
        row2.addView(button("7. CAN tanı", new Intent(this, CanProbeActivity.class)), lp());
        LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        r2.topMargin = dp(12);
        col.addView(row2, r2);

        ScrollView sv = new ScrollView(this);
        sv.setBackground(MainActivity.background(this));
        sv.addView(col);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        StringBuilder sb = new StringBuilder();
        try {
            UiModeManager um = (UiModeManager) getSystemService(UI_MODE_SERVICE);
            int nm = um.getNightMode();
            sb.append("Gece modu ayarı : ").append(nm == 1 ? "KAPALI" : nm == 2 ? "AÇIK" : nm == 0 ? "OTOMATİK" : String.valueOf(nm)).append('\n');
        } catch (Throwable t) {
            sb.append("Gece modu ayarı : ?\n");
        }
        boolean cfgNight = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        sb.append("Şu an gece modu : ").append(cfgNight ? "EVET" : "HAYIR").append('\n');
        PackageManager pm = getPackageManager();
        try {
            ApplicationInfo ai = pm.getApplicationInfo("com.android.launcher", PackageManager.MATCH_DISABLED_COMPONENTS);
            sb.append("Eski launcher   : ").append(ai.enabled ? "AÇIK" : "DEVRE DIŞI").append('\n');
        } catch (Throwable t) {
            sb.append("Eski launcher   : YOK\n");
        }
        try {
            sb.append("ADB             : ").append(Settings.Global.getInt(getContentResolver(), Settings.Global.ADB_ENABLED, -1) == 1 ? "AÇIK" : "KAPALI").append('\n');
        } catch (Throwable t) {
            sb.append("ADB             : ?\n");
        }
        sb.append("\nDevre dışı uygulamalar:\n");
        try {
            List<ApplicationInfo> all = pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS);
            int n = 0;
            for (ApplicationInfo a : all) {
                if (!a.enabled) {
                    sb.append("  ").append(a.packageName).append('\n');
                    n++;
                }
            }
            if (n == 0) sb.append("  (yok)\n");
        } catch (Throwable t) {
            sb.append("  ?\n");
        }
        status.setText(sb.toString());
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return t;
    }

    private LinearLayout.LayoutParams lp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(64), 1f);
        p.leftMargin = dp(6);
        p.rightMargin = dp(6);
        return p;
    }

    private TextView button(String s, final Intent target) {
        TextView t = text(s, 16, MainActivity.GOLD);
        t.setGravity(android.view.Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(MainActivity.TILE);
        g.setCornerRadius(dp(12));
        g.setStroke(Math.max(1, dp(1)), MainActivity.GOLD_DIM);
        t.setBackground(g);
        if (target != null) {
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(target);
                    } catch (Throwable e) {
                        UfukToast.makeText(RescueActivity.this, "Açılamadı", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
        return t;
    }
}
