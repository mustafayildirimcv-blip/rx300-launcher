package tr.rx300.launcher;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.widget.FrameLayout;
import android.os.Bundle;
import android.os.Handler;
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
    static final int TEXT = 0xFFFFFFFF;


    static final Locale TR = new Locale("tr", "TR");

    private TextView clock;
    private TextView date;
    SharedPreferences prefs;
    OemConsole oem;
    private TextView speedText;
    private TextView musicTitle, musicArtist;
    MapView map;
    MusicCard music;
    HomeClimateBar homeBar;
    BigTile[] bigTiles;
    /** Klima sayfası aynı bağlantıyı kullanır. */
    static Climate sharedClimate;
    NavController navCtl;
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




    @Override
    protected void onCreate(Bundle b) {
        Perf.start();
        final long tCreate = Perf.now();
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
        np.rightMargin = dp(8);
        np.leftMargin = dp(16);
        ov.navHolder = new FrameLayout(this);
        ov.navHolder.addView(slot, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        top.addView(ov.navHolder, np);

        // ---------------- sağ yarı: üstte Bluetooth müzik, altta büyük kısayollar
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        music = new MusicCard(this);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, 0, 0.95f);
        mlp.bottomMargin = dp(12);
        right.addView(music, mlp);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        String[] tn = {"Eve git", "İşe git", "Park", "Benzin", "Telefon", "Uygulamalar"};
        int[] tc = {0xFF3B82F6, 0xFF8B5CF6, 0xFF10B981, 0xFFF59E0B, 0xFFEC4899, 0xFF64748B};
        bigTiles = new BigTile[6];
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int k = 0; k < 3; k++) {
                final int idx = r * 3 + k;
                BigTile t = new BigTile(this, idx, tn[idx], tc[idx]);
                t.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        tile(idx);
                    }
                });
                if (idx < 2) t.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        savePlaceFromClipboard(idx == 0 ? "ev" : "is");
                        return true;
                    }
                });
                bigTiles[idx] = t;
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -1, 1f);
                if (k > 0) tp.leftMargin = dp(12);
                row.addView(t, tp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, 0, 1f);
            if (r > 0) rlp.topMargin = dp(12);
            grid.addView(row, rlp);
        }
        bigTiles[BigTile.PARK].setSub("en yakın 3");
        bigTiles[BigTile.PHONE].setSub("ZLink");
        right.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1.05f));
        LinearLayout.LayoutParams rcp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        rcp.topMargin = dp(8);
        rcp.bottomMargin = dp(8);
        rcp.leftMargin = dp(8);
        rcp.rightMargin = dp(16);
        top.addView(right, rcp);
        outer.addView(top, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---------------- alt klima paneli (haritanın üstünde duran ayrı pencere)
        ov.panelBox = new LinearLayout(this);
        ov.panelBox.setOrientation(LinearLayout.VERTICAL);
        ov.panelBox.setBackgroundColor(C);
        View line = new View(this);
        line.setBackgroundColor(OemConsole.LINE);
        ov.panelBox.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        // eski büyük panel ekranda değil; klima durumu, yön/fan adımları (sesli komutlar) için nesne duruyor
        oem = new OemConsole(this);
        ov.panelBox.removeAllViews();
        ov.panelBox.setBackgroundColor(0);
        homeBar = new HomeClimateBar(this, new HomeClimateBar.Actions() {
            @Override
            public void send(int cmd) {
                if (climate == null || !climate.send(cmd, 0))
                    android.widget.Toast.makeText(MainActivity.this, "Komut gitmedi", android.widget.Toast.LENGTH_SHORT).show();
            }

            @Override
            public void powerOn() {
                oem.powerOnFan2();
            }

            @Override
            public void openClimate() {
                startActivity(new Intent(MainActivity.this, ClimateActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            }
        });
        ov.panelBox.addView(homeBar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(Dims.HOME_BAR_H)));
        ov.panelH = dp(Dims.HOME_BAR_H);
        outer.addView(ov.panelBox, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ov.panelH));
        // Nereye? çubuğu haritanın sol üstünde
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(dp(Dims.SEARCH_W), dp(Dims.SEARCH_H), Gravity.TOP | Gravity.LEFT);
        slp.leftMargin = dp(16);
        slp.topMargin = dp(16);
        ov.srchBar = ov.searchPill();
        ov.navHolder.addView(ov.srchBar, slp);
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
                if (homeBar != null) homeBar.update(st);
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
        Perf.mark("ana ekran onCreate", tCreate);
    }

    private boolean firstFrame;

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && !firstFrame) {
            firstFrame = true;
            Perf.mark("ilk ekran görünür", Perf.now());
            // ekran çizildikten sonra: ses modeli arka planda açılsın, ilk sesli komut beklemesin
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    OfflineVoice.get(MainActivity.this).preload();
                }
            }, 4000);
        }
    }

    /** En yakın benzinlik: veri ilk seferde arka planda okunur. */
    private void nearestFuel(final android.location.Location l) {
        new Thread("benzin") {
            @Override
            public void run() {
                long t0 = Perf.now();
                boolean first = FuelData.all().length == 0;
                FuelActivity.ensureData(MainActivity.this);
                if (first) Perf.mark("benzin verisi", t0);
                final java.util.List<Object[]> f = FuelData.nearest(l.getLatitude(), l.getLongitude(), 1);
                if (f.isEmpty()) return;
                final String sub = ParkActivity.km(ParkData.dist(l.getLatitude(), l.getLongitude(), (Double) f.get(0)[4], (Double) f.get(0)[5]));
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (bigTiles != null) bigTiles[BigTile.FUEL].setSub(sub);
                    }
                });
            }
        }.start();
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
            refreshTiles(l);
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

    @Override
    protected void onStart() {
        super.onStart();
        // ana ekran görünürken çalışan zamanlayıcılar (arka planda boşuna uyanmasın)
        handler.removeCallbacks(alerts.blinkTick);
        handler.post(alerts.blinkTick);
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacks(alerts.blinkTick);
    }



    /** Harita yuvası: pencere gelene kadar sade bir yer tutucu. */
    /** Büyük kısayollar: 0 ev, 1 iş, 2 park, 3 benzin, 4 telefon (ZLink), 5 uygulamalar. */
    void tile(int i) {
        switch (i) {
            case BigTile.HOME: nav.goTo("ev"); break;
            case BigTile.WORK: nav.goTo("is"); break;
            case BigTile.PARK: startActivity(new Intent(this, ParkActivity.class)); break;
            case BigTile.FUEL: startActivity(new Intent(this, FuelActivity.class)); break;
            case BigTile.PHONE: voice.startCarPlay(); return;
            default: startActivity(new Intent(this, AppsActivity.class));
        }
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private long etaAt;
    private android.location.Location etaLoc;

    /** Kısayollardaki "Eve 25 dk", "İşe 18 dk", en yakın benzinlik: konum 300 m değişince ya da 3 dakikada bir. */
    void refreshTiles(android.location.Location l) {
        if (bigTiles == null || l == null) return;
        long now = System.currentTimeMillis();
        if (etaLoc != null && now - etaAt < 180000 && l.distanceTo(etaLoc) < 300) return;
        etaAt = now;
        etaLoc = l;
        nearestFuel(l);
        for (final int k : new int[]{BigTile.HOME, BigTile.WORK}) {
            String ll = prefs.getString("place_" + (k == 0 ? "ev" : "is"), k == 0 ? Places.HOME_LL : Places.WORK_LL);
            String[] p = ll.split(",");
            navCtl.eta(l, Double.parseDouble(p[0].trim()), Double.parseDouble(p[1].trim()), new NavController.EtaCb() {
                @Override
                public void done(double sec, double meters) {
                    if (sec < 0) bigTiles[k].setSub("");
                    else if (meters < 300) bigTiles[k].setSub("buradasın");
                    else bigTiles[k].setSub(Math.max(1, Math.round(sec / 60)) + " dk · " + ParkActivity.km(meters / 1000));
                }
            });
        }
    }

    /** Haritanın alt kısmında başka bir pencerenin kapattığı yükseklik (klima çubuğu düzenin içinde: yok). */
    int mapCover(View v) {
        return 0;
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
        if (music != null) music.start();
        if (dr.loc != null) {
            etaAt = 0;
            refreshTiles(dr.loc);
        }
    }


    @Override
    protected void onPause() {
        super.onPause();
        stopGps();
        if (music != null) music.stop();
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
                ov.panelBox.getLocationOnScreen(xy);
                swOk = swY < xy[1];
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
