package tr.rx300.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AppsActivity extends Activity {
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


    private List<Apps.App> apps;
    private PackageManager pm;
    private final java.util.Map<String, Drawable> iconCache = new java.util.concurrent.ConcurrentHashMap<>();

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ufukColors();
        Ui.apply(this);   // ekran boyutuna göre ölçek (tasarım 1280×720)
        getWindow().setStatusBarColor(BGc);
        getWindow().setNavigationBarColor(BGc);
        pm = getPackageManager();
        apps = Apps.load(this);
        Bg.run(new Runnable() {
            @Override
            public void run() {
                for (Apps.App app : apps) {
                    String key = app.info.activityInfo.packageName + "/" + app.info.activityInfo.name;
                    if (!iconCache.containsKey(key)) {
                        try {
                            iconCache.put(key, app.info.loadIcon(pm));
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        });

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(MainActivity.background(this));
        root.setPadding(dp(32), dp(16), dp(32), dp(14));

        TextView title = new TextView(this);
        title.setText("‹  Uygulamalar");
        title.setTextColor(GOLDc);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(MainActivity.light());
        title.setLetterSpacing(0.08f);
        title.setPadding(dp(4), dp(4), 0, dp(14));
        if (ufukOn) Ufuk.styleBack(title, "Uygulamalar");
        title.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        if (ufukOn) {
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
            tl.bottomMargin = dp(14);
            root.addView(title, tl);
        } else root.addView(title);

        GridView grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setHorizontalSpacing(dp(16));
        grid.setVerticalSpacing(dp(16));
        grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        grid.setAdapter(new BaseAdapter() {
            // ilk altı kutu: launcher'ın kendi sayfaları
            public int getCount() { return apps.size() + 6; }
            public Object getItem(int p) { return p < 6 ? null : apps.get(p - 6); }
            public long getItemId(int p) { return p; }
            public View getView(int p, View cv, ViewGroup parent) {
                LinearLayout tile = cv instanceof LinearLayout ? (LinearLayout) cv : newTile();
                ImageView iv = (ImageView) tile.getChildAt(0);
                VectorIcon vec = (VectorIcon) tile.getChildAt(1);
                TextView lbl = (TextView) tile.getChildAt(2);

                if (p < 6) {
                    iv.setVisibility(View.GONE);
                    vec.setVisibility(View.VISIBLE);
                    vec.setKind(p);
                    lbl.setText(p == 0 ? "Benzin" : p == 1 ? "GPS Durumu" : p == 2 ? "Performans" : p == 3 ? "Yol Bilgisayarı" : p == 4 ? "Dünya Radyosu" : "My Address");
                } else {
                    vec.setVisibility(View.GONE);
                    iv.setVisibility(View.VISIBLE);
                    Apps.App app = apps.get(p - 6);
                    lbl.setText(app.label);
                    String key = app.info.activityInfo.packageName + "/" + app.info.activityInfo.name;
                    Drawable d = iconCache.get(key);
                    if (d == null) {
                        try {
                            d = app.info.loadIcon(pm);
                            iconCache.put(key, d);
                        } catch (Throwable ignored) {
                        }
                    }
                    iv.setImageDrawable(d);
                }
                return tile;
            }
        });
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> a, View v, int p, long id) {
                if (p < 6) {
                    Class<?> cls = p == 0 ? FuelActivity.class
                            : p == 1 ? GpsActivity.class
                            : p == 2 ? PerfActivity.class
                            : p == 3 ? TripActivity.class
                            : p == 4 ? RadioActivity.class
                            : MyAddressActivity.class;
                    startActivity(new Intent(AppsActivity.this, cls));
                    finish();
                    return;
                }
                ResolveInfo r = apps.get(p - 6).info;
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
        setContentView(ufukOn ? root : LeftBar.wrap(this, root, LeftBar.APPS));
    }

    private LinearLayout newTile() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(12), dp(16), dp(12), dp(14));
        box.setMinimumHeight(dp(148));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, bg(ufukOn ? Ufuk.mix(BGc, ACC, 0.15f) : 0xFF1D2738, ufukOn ? ACC : GOLDc));
        s.addState(new int[]{}, bg(ufukOn ? CARD : 0xFF131822, ufukOn ? LINE : 0xFF263042));
        box.setBackground(s);

        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(72), dp(72));
        ip.bottomMargin = dp(12);
        box.addView(iv, ip);

        VectorIcon vec = new VectorIcon(this);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(dp(72), dp(72));
        vp.bottomMargin = dp(12);
        box.addView(vec, vp);

        TextView lbl = new TextView(this);
        lbl.setGravity(Gravity.CENTER);
        lbl.setTextColor(TEXTc);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        lbl.setTypeface(UfukFont.med());
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(lbl, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private GradientDrawable bg(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(18));
        g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }

    /** Modern vektörel uygulama ikonları (Benzin, GPS, Performans, Yol Bilgisayarı, Dünya Radyosu). */
    private static final class VectorIcon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        {
            UfukFont.tnum(p);
        }
        private final RectF rf = new RectF();
        private final Path path = new Path();
        private int kind;

        VectorIcon(Context c) {
            super(c);
        }

        void setKind(int k) {
            if (kind != k) {
                kind = k;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, r = Math.min(w, h) * 0.46f;
            int bgCol = kind == 0 ? 0x26FB923C : kind == 1 ? 0x2638BDF8 : kind == 2 ? 0x26F59E0B : kind == 3 ? 0x26D4AF37 : 0x2634D399;
            int fgCol = kind == 0 ? 0xFFFB923C : kind == 1 ? 0xFF8FE9FF : kind == 2 ? 0xFFF59E0B : kind == 3 ? 0xFFD4AF37 : 0xFF4ADE80;

            p.setStyle(Paint.Style.FILL);
            p.setColor(bgCol);
            rf.set(cx - r, cy - r, cx + r, cy + r);
            c.drawRoundRect(rf, r * 0.55f, r * 0.55f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(r * 0.08f);
            p.setColor((fgCol & 0x00FFFFFF) | 0x66000000);
            c.drawRoundRect(rf, r * 0.55f, r * 0.55f, p);

            p.setColor(fgCol);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(r * 0.13f);

            if (kind == 0) {
                // Benzin pompası
                rf.set(cx - r * 0.36f, cy - r * 0.42f, cx + r * 0.18f, cy + r * 0.44f);
                c.drawRoundRect(rf, r * 0.12f, r * 0.12f, p);
                c.drawLine(cx - r * 0.22f, cy - r * 0.12f, cx + r * 0.04f, cy - r * 0.12f, p);
                c.drawLine(cx + r * 0.22f, cy - r * 0.18f, cx + r * 0.42f, cy + r * 0.05f, p);
                c.drawLine(cx + r * 0.42f, cy + r * 0.05f, cx + r * 0.42f, cy + r * 0.34f, p);
            } else if (kind == 1) {
                // GPS: hedef halkası + merkez nokta
                c.drawCircle(cx, cy, r * 0.42f, p);
                float tick = r * 0.18f;
                c.drawLine(cx, cy - r * 0.62f, cx, cy - r * 0.42f - tick * 0.2f, p);
                c.drawLine(cx, cy + r * 0.42f + tick * 0.2f, cx, cy + r * 0.62f, p);
                c.drawLine(cx - r * 0.62f, cy, cx - r * 0.42f - tick * 0.2f, cy, p);
                c.drawLine(cx + r * 0.42f + tick * 0.2f, cy, cx + r * 0.62f, cy, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, r * 0.14f, p);
            } else if (kind == 2) {
                // Performans: hız yayı + ibre
                rf.set(cx - r * 0.52f, cy - r * 0.42f, cx + r * 0.52f, cy + r * 0.62f);
                c.drawArc(rf, 150, 240, false, p);
                c.drawLine(cx, cy + r * 0.12f, cx + r * 0.34f, cy - r * 0.22f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy + r * 0.12f, r * 0.11f, p);
            } else if (kind == 3) {
                // Yol Bilgisayarı: kıvrımlı rota çizgisi
                path.rewind();
                path.moveTo(cx - r * 0.42f, cy + r * 0.36f);
                path.cubicTo(cx - r * 0.42f, cy - r * 0.1f, cx + r * 0.42f, cy + r * 0.1f, cx + r * 0.42f, cy - r * 0.36f);
                c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx - r * 0.42f, cy + r * 0.36f, r * 0.13f, p);
                c.drawCircle(cx + r * 0.42f, cy - r * 0.36f, r * 0.15f, p);
            } else if (kind == 4) {
                // Dünya Radyosu: radyo dalgaları
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy + r * 0.18f, r * 0.13f, p);
                p.setStyle(Paint.Style.STROKE);
                rf.set(cx - r * 0.36f, cy - r * 0.18f, cx + r * 0.36f, cy + r * 0.54f);
                c.drawArc(rf, 210, 120, false, p);
                rf.set(cx - r * 0.62f, cy - r * 0.44f, cx + r * 0.62f, cy + r * 0.80f);
                c.drawArc(rf, 210, 120, false, p);
            } else {
                // My Address: Ev silueti
                path.rewind();
                path.moveTo(cx - r * 0.48f, cy - r * 0.02f);
                path.lineTo(cx, cy - r * 0.46f);
                path.lineTo(cx + r * 0.48f, cy - r * 0.02f);
                c.drawPath(path, p);
                rf.set(cx - r * 0.34f, cy - r * 0.04f, cx + r * 0.34f, cy + r * 0.44f);
                c.drawRect(rf, p);
            }
        }
    }
}
