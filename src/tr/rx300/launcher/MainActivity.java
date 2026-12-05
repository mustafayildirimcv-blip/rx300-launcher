package tr.rx300.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.UiModeManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    final DriveAlerts alerts = new DriveAlerts(this);
    final NavLauncher nav = new NavLauncher(this);
    final VoiceController voice = new VoiceController(this);
    final HomeOverlays ov = new HomeOverlays(this);

    static final int BG = 0xFF181715;
    static final int TILE = 0xFF1C1E22;
    static final int TILE_PRESSED = 0xFF2E3238;
    static final int GOLD = 0xFFF1F3F4;  // birincil yazı (beyaz)
    static final int GOLD_DIM = 0xFF9AA0A6;  // ikincil yazı (gri)
    static final int ACCENT = 0xFF5CB8FF;  // açık durum (mavi)
    static final int TEXT = 0xFFFFFFFF;

    static final String[] DEF_PKG = {
            "com.zjinnova.zlink",
            "com.nwd.radio",
            "com.nwd.bt.music",
            "com.nwd.android.phone",
            "com.android.car.setting",
            null
    };
    static final String[] DEF_NAME = {"ZLink", "Radyo", "Müzik", "Telefon", "Araç", "Uygulamalar"};
    static final String[] RAIL_LABEL = {"ZLink", "Radyo", "Müzik", "Telefon", "Araç", "Uygulama"};
    static final String[] ICON = {"ic_link", "ic_radio", "ic_music", "ic_phone", "ic_car", "ic_apps"};

    static final Locale TR = new Locale("tr", "TR");

    private TextView clock;
    private TextView date;
    private final TextView[] tiles = new TextView[DEF_NAME.length];
    SharedPreferences prefs;
    OemConsole oem;
    private TextView speedText;
    private TextView musicTitle, musicArtist;
    MapView map;
    /** Klima sayfası aynı bağlantıyı kullanır. */
    static Climate sharedClimate;
    NavController navCtl;
    private final int[] coverXY = new int[2];
    private int screenH;
    private TextView defogBtn, defrostBtn, modeStatus, homeBtn, workBtn;
    private volatile long clockOffset;
    android.location.Location lastLoc;
    ClimateMacro macro;

    Climate climate;
    private LinearLayout voltRow;
    private TextView voltText;
    private VoltBar voltBar;
    final Handler handler = new Handler();
    private final Runnable voltTick = new Runnable() {
        @Override
        public void run() {
            updateVoltage();
            handler.postDelayed(this, 5000);
        }
    };

    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            updateTime();
        }
    };

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    static Typeface light() {
        return Typeface.create("sans-serif", Typeface.NORMAL);
    }

    static final int CARD = 0xFF161A1F;



    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.apply(this);   // ekran boyutuna göre ölçek (tasarım 1280×720)
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        prefs = getSharedPreferences("rx", MODE_PRIVATE);
        try {
            UiModeManager um = (UiModeManager) getSystemService(UI_MODE_SERVICE);
            if (um != null && um.getNightMode() != UiModeManager.MODE_NIGHT_NO) {
                um.setNightMode(UiModeManager.MODE_NIGHT_NO);
            }
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }

        final int C = OemConsole.BG;
        getWindow().setStatusBarColor(C);
        getWindow().setNavigationBarColor(C);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(C);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);

        // ---------------- sol ince ikon şeridi
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        rail.setPadding(0, dp(10), 0, dp(10));
        rail.setBackgroundColor(0xFF10151C);
        int[] order = {0, 2, 3, 5}; // Radyo ve Araç "Uygulama" menüsünde
        for (int k = 0; k < order.length; k++) {
            final int i = order[k];
            TextView t = railIcon(ICON[i], k == 0, RAIL_LABEL[i]);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    open(i);
                }
            });
            t.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    if (DEF_PKG[i] != null) assign(i);
                    return true;
                }
            });
            tiles[i] = t;
            rail.addView(t, cell());
        }
        View sep = new View(this);
        sep.setBackgroundColor(OemConsole.LINE);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(30), Math.max(1, dp(1)));
        sp.topMargin = dp(6);
        sp.bottomMargin = dp(6);
        rail.addView(sep, sp);
        for (final String key : new String[]{"ev", "is"}) {
            TextView t = railIcon(key.equals("ev") ? "ic_home" : "ic_work", false, key.equals("ev") ? "Ev" : "İş");
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    nav.goTo(key);
                }
            });
            t.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    savePlaceFromClipboard(key);
                    return true;
                }
            });
            rail.addView(t, cell());
        }
        TextView sr = railIcon("ic_search", false, "Nereye?");
        sr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, NereyeActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            }
        });
        rail.addView(sr, cell());
        TextView pk = railIcon("ic_park", false, "Park");
        pk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, ParkActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            }
        });
        rail.addView(pk, cell());
        TextView sp2 = railIcon("ic_speed", false, "Seyir");
        sp2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSpeed();
            }
        });
        rail.addView(sp2, cell());
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(RAIL_W(), LinearLayout.LayoutParams.MATCH_PARENT);
        top.addView(rail, rp);

        // ---------------- büyük harita yuvası
        map = new MapView(this, new MapView.Listener() {
            @Override
            public void onNavigate(double lat, double lon, String name) {
                nav.navigateTo(String.format(Locale.US, "%.6f,%.6f", lat, lon), name, name);
            }

            @Override
            public void onFullMap() {
                nav.openNav();
            }

            @Override
            public int coverBottom(View v) {
                return mapCover(v);
            }

            @Override
            public void onStopNav() {
                if (navCtl != null) navCtl.stop();
            }
        });
        navCtl = new NavController(this, new NavController.View() {
            @Override
            public void onRoute(RoutePlan p) {
                map.setRoute(p);
                if (p != null) map.setSession(navCtl.session);
                ov.setNavigating(p != null);
                if (p != null && !hasWindowFocus()) {
                    // başka bir ekrandan (sesli komut, park listesi) başlatıldıysa ana ekranı öne getir
                    Intent i = new Intent(MainActivity.this, MainActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                    startActivity(i);
                }
            }

            @Override
            public void onProgress(NavSession s) {
                map.setSession(s);
            }
        });
        View slot = map;
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        np.topMargin = dp(8);
        np.bottomMargin = dp(8);
        np.rightMargin = dp(10);
        np.leftMargin = dp(8);
        ov.navHolder = new FrameLayout(this);
        ov.navHolder.addView(slot, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        top.addView(ov.navHolder, np);
        outer.addView(top, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---------------- alt klima paneli (haritanın üstünde duran ayrı pencere)
        ov.panelBox = new LinearLayout(this);
        ov.panelBox.setOrientation(LinearLayout.VERTICAL);
        ov.panelBox.setBackgroundColor(C);
        View line = new View(this);
        line.setBackgroundColor(OemConsole.LINE);
        ov.panelBox.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        oem = new OemConsole(this);
        ov.panelBox.addView(oem, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(Dims.CLIMATE_H)));
        ov.panelH = dp(Dims.CLIMATE_H) + Math.max(1, dp(1));
        ov.overlayMode = ov.canOverlay();
        if (ov.overlayMode) {
            ov.addOverlays();
        } else {
            outer.addView(ov.panelBox, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ov.panelH));
            // pencere izni yoksa (telefon): Nereye? çubuğu haritanın sol üstünde, düzen içinde
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(dp(Dims.SEARCH_W), dp(Dims.SEARCH_H), Gravity.TOP | Gravity.LEFT);
            slp.leftMargin = dp(16);
            slp.topMargin = dp(16);
            ov.srchBar = ov.searchPill();
            ov.navHolder.addView(ov.srchBar, slp);
        }
        handler.postDelayed(ov.autoPlay, 10000);
        // araç açılınca Spotify kaldığı yerden çalar // ilk 1 dakikadan sonra klima kendiliğinden gizlenir

        // eski parçalar (görünmez, kodun geri kalanı için)
        clock = new TextView(this);
        date = new TextView(this);
        speedText = new TextView(this);
        musicTitle = new TextView(this);
        musicArtist = new TextView(this);

        climate = new Climate(this, new Climate.Listener() {
            @Override
            public void onClimate(Climate.State st) {
                oem.update(st);
                if (ClimateActivity.current != null) ClimateActivity.current.onClimate(st);
                if (st != null && st.valid && !st.power && !st.frontDefog && !st.rearDefog && activeMode != null && !macro.busy()) {
                    activeMode.setLit(false);
                    activeMode.setStatus(null);
                    activeMode = null;
                }
            }
        });
        oem.setClimate(climate);
        sharedClimate = climate;
        oem.roadInfo.setVisibility(View.INVISIBLE);
        oem.badge.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                alerts.radarDialog();
                return true;
            }
        });
        Drive.get(this).add(alerts.driveL);
        try {
            getApplicationContext().registerReceiver(voice.wheelKey, new android.content.IntentFilter("com.nwd.action.ACTION_KEY_VALUE"));
        } catch (Throwable t) {
            android.util.Log.e("RXSES", "tuş alıcısı", t);
        }
        climate.start();
        macro = new ClimateMacro(climate);
        oem.setModeListener(new OemConsole.ModeListener() {
            @Override
            public void onMode(boolean defrost, OemConsole.ModeView v) {
                runMode(defrost ? ClimateMacro.DEFROST : ClimateMacro.DEFOG, v);
            }
        });

        voltRow = new LinearLayout(this);
        voltText = new TextView(this);
        voltBar = new VoltBar(this);
        voltRow.setVisibility(View.GONE);

        setContentView(outer);
        handlePlaceExtras(getIntent());
    }


    static Drawable background(Context c) {
        return new android.graphics.drawable.ColorDrawable(BG);
    }

    /** Ana ekranın konumu: ayrı GPS kaydı yok, Drive'ın tek GPS dinleyicisinden gelir. */
    private final Drive.Listener gps = new Drive.Listener() {
        @Override
        public void onDrive(Drive d) {
            android.location.Location l = d.loc;
            if (l == null) return;
            lastLoc = l;
            if (map != null) map.setLocation(l);
            if (speedText != null) {
                speedText.setText(l.hasSpeed() ? Math.round(l.getSpeed() * 3.6f) + " KM/SA" : "-- KM/SA");
            }
            if (android.location.LocationManager.GPS_PROVIDER.equals(l.getProvider()) && l.getTime() > 1600000000000L) {
                long off = l.getTime() - System.currentTimeMillis();
                // 30 sn'den küçük farkları yok say (GPS gecikmesi)
                clockOffset = Math.abs(off) > 30000 ? off : 0;
                updateTime();
            }
        }
    };

    private void startGps() {
        Drive.get(this).add(gps);
    }

    private void stopGps() {
        Drive.get(this).remove(gps);
    }

    private static final java.util.regex.Pattern COORD = java.util.regex.Pattern.compile("(-?\\d{1,2}\\.\\d{3,})\\s*[,; ]\\s*(-?\\d{1,3}\\.\\d{3,})");

    private static String parseCoord(CharSequence cs) {
        if (cs == null) return null;
        java.util.regex.Matcher m = COORD.matcher(cs);
        if (!m.find()) return null;
        double la = Double.parseDouble(m.group(1)), lo = Double.parseDouble(m.group(2));
        if (Math.abs(la) > 90 || Math.abs(lo) > 180) return null;
        return m.group(1) + "," + m.group(2);
    }

    private void handlePlaceExtras(Intent i) {
        if (i == null) return;
        // Nereye? ekranından gelen hedef
        final String ll = i.getStringExtra("nav_ll");
        final String key = i.getStringExtra("nav_key");
        if (ll != null || key != null) {
            final String nm = i.getStringExtra("nav_name");
            i.removeExtra("nav_ll");
            i.removeExtra("nav_key");
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (key != null) nav.goTo(key);
                    else nav.navigateTo(ll, nm == null ? "Hedef" : nm, nm == null ? ll : nm);
                }
            }, 400);
        }
        for (String k : new String[]{"ev", "is"}) {
            String v = parseCoord(i.getStringExtra(k));
            if (v != null) {
                prefs.edit().putString("place_" + k, v).apply();
                Toast.makeText(this, (k.equals("ev") ? "Ev" : "İş") + " kaydedildi: " + v, Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handlePlaceExtras(i);
    }

    private void savePlaceFromClipboard(String key) {
        String name = key.equals("ev") ? "Ev" : "İş";
        CharSequence cs = null;
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        String v = parseCoord(cs);
        if (v == null) {
            Toast.makeText(this, "Panoda koordinat yok. Organic Maps'te " + name + " yer iminin koordinatına dokunup kopyala, sonra bu düğmeyi basılı tut.", Toast.LENGTH_LONG).show();
            return;
        }
        prefs.edit().putString("place_" + key, v).apply();
        Toast.makeText(this, name + " kaydedildi: " + v, Toast.LENGTH_LONG).show();
    }

    private OemConsole.ModeView activeMode;

    void runMode(ClimateMacro.Target t, final OemConsole.ModeView k) {
        if (activeMode == k) {
            // aynı moda tekrar basıldı: her şeyi kapat
            activeMode = null;
            k.setStatus("kapanıyor…");
            macro.run(ClimateMacro.ALL_OFF, new ClimateMacro.Progress() {
                @Override
                public void onStatus(String text, boolean done) {
                    if (done) {
                        k.setLit(false);
                        k.setStatus(null);
                    }
                }
            });
            return;
        }
        if (activeMode != null) {
            activeMode.setLit(false);
            activeMode.setStatus(null);
        }
        activeMode = k;
        k.setLit(true);
        macro.run(t, new ClimateMacro.Progress() {
            @Override
            public void onStatus(String text, boolean done) {
                if (activeMode != k) return;
                k.setStatus(done ? null : "ayarlanıyor…");
            }
        });
    }

    int RAIL_W() {
        return dp(Dims.RAIL_W);
    }

    private LinearLayout.LayoutParams cell() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(Dims.RAIL_CELL_W), dp(Dims.RAIL_CELL_H));
        p.topMargin = dp(2);
        p.bottomMargin = dp(2);
        return p;
    }

    /** Sol şerit düğmesi: yalnızca ikon, yazı yok (Lexus tarzı). */
    private TextView railIcon(String name, boolean accent, String label) {
        TextView t = new TextView(this);
        t.setGravity(Gravity.CENTER);
        t.setContentDescription(label);
        StateListDrawable s = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(0xFF243042);
        dn.setCornerRadius(dp(12));
        s.addState(new int[]{android.R.attr.state_pressed}, dn);
        s.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        t.setBackground(s);
        Drawable d = OemConsole.icon(this, name);
        if (d != null) {
            d.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFFEEF2F7, android.graphics.PorterDuff.Mode.SRC_IN));
            d.setBounds(0, 0, dp(32), dp(32));
            t.setCompoundDrawables(null, d, null, null);
        } else {
            t.setText(label);
            t.setTextColor(0xFFEEF2F7);
        }
        return t;
    }

    @Override
    protected void onStart() {
        super.onStart();
        // ana ekran görünürken çalışan zamanlayıcılar (arka planda boşuna uyanmasın)
        handler.removeCallbacks(alerts.blinkTick);
        handler.post(alerts.blinkTick);
        ov.overlaysVisible(true);
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacks(alerts.blinkTick);
        ov.overlaysVisible(false);
    }



    /** Harita yuvası: pencere gelene kadar sade bir yer tutucu. */
    /** Haritanın alt kısmında klima panelinin (ayrı pencere) kapattığı yükseklik. */
    int mapCover(View v) {
        if (!(ov.overlaysUp && ov.panelShown)) return 0;
        if (screenH == 0) {
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            getWindowManager().getDefaultDisplay().getRealMetrics(dm);
            screenH = dm.heightPixels;
        }
        v.getLocationOnScreen(coverXY);
        return Math.max(0, coverXY[1] + v.getHeight() - (screenH - ov.panelH));
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        Ui.apply(this);   // sistem yoğunluğu sıfırlayabilir
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_BACKGROUND && map != null) map.release();
    }


    void mediaKey(int code) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code));
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code));
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
    }

    private void setLabel(TextView t, String s) {
        if (t.getCompoundDrawables()[1] == null) t.setText(s.toUpperCase(TR));
    }

    private String label(int i) {
        return prefs.getString("n" + i, DEF_NAME[i]);
    }

    private String pkg(int i) {
        return prefs.getString("p" + i, DEF_PKG[i]);
    }

    private void open(int i) {
        if (DEF_PKG[i] == null) {
            startActivity(new Intent(this, AppsActivity.class));
            return;
        }
        String p = pkg(i);
        Intent li = p == null ? null : getPackageManager().getLaunchIntentForPackage(p);
        if (li == null && "com.nwd.bt.music".equals(p)) {
            // Bluetooth müzik uygulamasının başlatıcı simgesi yoksa ana ekranını doğrudan aç
            Intent q = new Intent(Intent.ACTION_MAIN).setPackage(p);
            List<ResolveInfo> r = getPackageManager().queryIntentActivities(q, 0);
            if (!r.isEmpty()) li = new Intent(Intent.ACTION_MAIN).setClassName(p, r.get(0).activityInfo.name);
        }
        if (li == null) {
            Toast.makeText(this, label(i) + " bulunamadı. Değiştirmek için basılı tutun.", Toast.LENGTH_LONG).show();
            return;
        }
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(li, Apps.fullscreen());
        } catch (Exception e) {
            Toast.makeText(this, "Açılamadı: " + label(i), Toast.LENGTH_SHORT).show();
        }
    }

    private void assign(final int i) {
        final List<ResolveInfo> apps = Apps.load(this);
        final CharSequence[] names = new CharSequence[apps.size()];
        for (int k = 0; k < apps.size(); k++) names[k] = apps.get(k).loadLabel(getPackageManager());
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(DEF_NAME[i] + " düğmesine uygulama seç")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String p = apps.get(w).activityInfo.packageName;
                        String n = names[w].toString();
                        prefs.edit().putString("p" + i, p).putString("n" + i, n).apply();
                        setLabel(tiles[i], n);
                    }
                })
                .setNegativeButton("Varsayılana dön", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        prefs.edit().remove("p" + i).remove("n" + i).apply();
                        setLabel(tiles[i], DEF_NAME[i]);
                    }
                })
                .show();
    }

    private void updateTime() {
        Date now = new Date(System.currentTimeMillis() + clockOffset);
        android.text.SpannableString cs = new android.text.SpannableString(new SimpleDateFormat("HH:mm", TR).format(now));
        cs.setSpan(new android.text.style.ForegroundColorSpan(0xFFFF5C1C), 2, 3, 0);
        clock.setText(cs);
        date.setText(new SimpleDateFormat("HH:mm  ·  EEEE dd.MM", TR).format(now).toUpperCase(TR));
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.apply(this);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(tick, f);
        updateTime();
        handler.removeCallbacks(voltTick);
        handler.post(voltTick);
        startGps();
        Drive.askLocation(this);
        Drive dr = Drive.get(this);
        if (dr.loc != null) map.setLocation(dr.loc);
    }


    @Override
    protected void onPause() {
        super.onPause();
        stopGps();
        handler.removeCallbacks(voltTick);
        try {
            unregisterReceiver(tick);
        } catch (Exception ignored) {
            RxLog.w(ignored);
        }
    }

    private void updateVoltage() {
        float v = Voltage.read(this);
        if (Float.isNaN(v)) {
            voltRow.setVisibility(View.GONE);
            return;
        }
        voltRow.setVisibility(View.VISIBLE);
        voltText.setText(String.format(TR, "%.1f V", v));
        int c = (v < 11.8f || v > 15.0f) ? 0xFFD0664E : TEXT;
        voltText.setTextColor(c);
        voltBar.set(v);
    }


    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (ov.overlaysUp) {
            try {
                ov.wm.removeView(ov.panelBox);
                if (ov.srchBar != null) ov.wm.removeView(ov.srchBar);
            } catch (Throwable ignored) {
                RxLog.w(ignored);
            }
            ov.overlaysUp = false;
        }
        if (climate != null) climate.stop();
        Drive.get(this).remove(alerts.driveL);
        try {
            getApplicationContext().unregisterReceiver(voice.wheelKey);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        if (voice.recog != null) voice.recog.destroy();
        if (voice.mic != null) voice.mic.hide();
        voice.radioDuck(false);
        OfflineVoice.get(this).stop();
        if (voice.tts != null) voice.tts.shutdown();
        if (alerts.tone != null) alerts.tone.release();
    }


    // ---------------------------------------------------------------- hız sayfası
    void openSpeed() {
        startActivity(new Intent(this, SpeedActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private float swX, swY;
    private boolean swOk;

    /** Klima panelinin dışında sağdan sola kaydırınca hız sayfası açılır. */
    private int swEdge;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                swX = e.getRawX();
                swY = e.getRawY();
                int[] xy = new int[2];
                oem.getLocationOnScreen(xy);
                swOk = ov.overlaysUp || !ov.panelShown || swY < xy[1];
                // haritanın içinden başlayan kaydırma haritayı kaydırır; sayfa değiştirmek için kenardan başla
                swEdge = 0;
                if (map != null) {
                    int[] mxy = new int[2];
                    map.getLocationOnScreen(mxy);
                    boolean inMap = swX >= mxy[0] && swX <= mxy[0] + map.getWidth() && swY >= mxy[1] && swY <= mxy[1] + map.getHeight();
                    if (inMap) {
                        if (swX < mxy[0] + dp(70)) swEdge = -1;
                        else if (swX > mxy[0] + map.getWidth() - dp(70)) swEdge = 1;
                        else swOk = false;
                    }
                }
                break;
            case android.view.MotionEvent.ACTION_UP:
                float dx = e.getRawX() - swX, dy = e.getRawY() - swY;
                if (swOk && swEdge >= 0 && dx < -dp(140) && Math.abs(dy) < Math.abs(dx) * 0.6f) {
                    swOk = false;
                    openSpeed();
                    e.setAction(android.view.MotionEvent.ACTION_CANCEL);
                } else if (swOk && swEdge <= 0 && dx > dp(140) && Math.abs(dy) < Math.abs(dx) * 0.6f) {
                    // soldaki sayfa: hareketli klima
                    swOk = false;
                    startActivity(new Intent(this, ClimateActivity.class));
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                    e.setAction(android.view.MotionEvent.ACTION_CANCEL);
                }
                break;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public void onBackPressed() {
        // Ana ekranda geri tuşu bir şey yapmaz.
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        Drive.get(this).start();
        if (code == 78 && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) voice.listen();
    }
}
