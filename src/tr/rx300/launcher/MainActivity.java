package tr.rx300.launcher;

import android.app.Activity;
import android.app.UiModeManager;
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
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import java.util.Locale;

/**
 * Ana ekran: solda harita, sağda müzik + büyük kısayollar (HomeTiles), altta klima çubuğu (HomeClimate).
 * Sesli komutlar VoiceController'da, sürüş uyarıları DriveAlerts'te, navigasyon NavLauncher/NavController'da.
 */
public class MainActivity extends Activity {
    static volatile MainActivity current;
    final DriveAlerts alerts = new DriveAlerts(this);
    final NavLauncher nav = new NavLauncher(this);
    final VoiceController voice = new VoiceController(this);
    final HomeOverlays ov = new HomeOverlays(this);
    final HomeTiles tiles = new HomeTiles(this);
    final HomePlaces places = new HomePlaces(this);
    final HomeClimate hvac = new HomeClimate(this);
    final BtAnnounce btSay = new BtAnnounce(this);

    static final int BG = 0xFF181715;
    static final int TILE = 0xFF1C1E22;
    static final int TILE_PRESSED = 0xFF2E3238;
    static final int GOLD = 0xFFF1F3F4;  // birincil yazı (beyaz)
    static final int GOLD_DIM = 0xFF9AA0A6;  // ikincil yazı (gri)
    static final int TEXT = 0xFFFFFFFF;

    static final Locale TR = new Locale("tr", "TR");

    SharedPreferences prefs;
    ClimateCtl ctl;
    MapView map;
    MusicCard music;
    HomeClimateBar homeBar;
    /** Klima sayfası aynı bağlantıyı kullanır. */
    static Climate sharedClimate;
    NavController navCtl;
    android.location.Location lastLoc;
    ClimateMacro macro;
    Climate climate;
    final Handler handler = new Handler();

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    static android.graphics.drawable.Drawable background(android.content.Context c) {
        return new android.graphics.drawable.ColorDrawable(BG);
    }

    static Typeface light() {
        return UfukFont.reg();
    }

    @Override
    protected void onCreate(Bundle b) {
        Perf.start();
        final long tCreate = Perf.now();
        UfukFont.init(this);                    // Inter; görünümler kurulmadan önce
        UfukWindow.install(getApplication());   // bütün sayfalar: zemin, kaydırma, yazı, bildirimler
        // ölçüm altyapısı (Performans sayfası): kare süreleri, CPU/bellek örnekleri, çökme kaydı
        PerfMonitor.get(this).start(getApplication());
        PerfMonitor.get(this).watch(this);
        super.onCreate(b);
        current = this;
        Ui.apply(this);   // ekran boyutuna göre ölçek (tasarım 1280×720)
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        prefs = getSharedPreferences("rx", MODE_PRIVATE);
        if (getExternalFilesDir(null) == null) waitStorage(0);
        try {
            // sistem karanlık modu hiçbir zaman
            UiModeManager um = (UiModeManager) getSystemService(UI_MODE_SERVICE);
            if (um != null && um.getNightMode() != UiModeManager.MODE_NIGHT_NO) um.setNightMode(UiModeManager.MODE_NIGHT_NO);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }

        // Tasarım 2: tek sahne. Harita bütün ekranı kaplar; müzik + kısayollar sağda yüzen cam sütun,
        // klima altta yüzen dock. Tam ekran haritada sağ sütun kayarak gizlenir.
        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(Theme.BG0);
        dockH = dp(Dims.HOME_BAR_H);
        int g = dp(Theme.GAP);

        outer.addView(buildMap(), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        rightCol = tiles.build();
        rightCol.setVisibility(View.GONE);
        FrameLayout.LayoutParams rcp = new FrameLayout.LayoutParams(dp(Dims.RIGHT_COL_W), dp(220), Gravity.RIGHT | Gravity.TOP);
        rcp.topMargin = 2 * g + dp(Dims.SEARCH_H);
        rcp.rightMargin = g;
        outer.addView(rightCol, rcp);
        addMapModeButton(outer, g);
        addThemeButton(outer, g);
        addTourButton(outer, g);
        addModeButton(outer, g);
        gpsBadge = new GpsBadge(this);
        FrameLayout.LayoutParams gpsLp = new FrameLayout.LayoutParams(dp(96), dp(Dims.SEARCH_H), Gravity.TOP | Gravity.RIGHT);
        gpsLp.topMargin = g;
        gpsLp.rightMargin = g;
        outer.addView(gpsBadge, gpsLp);
        map.setNightMode(prefs.getBoolean("map_night", Theme.DARK_MAP));
        extremeMode = prefs.getBoolean("extreme_mode", false);

        // alt: yüzen klima dock'u
        ov.panelBox = new LinearLayout(this);
        ov.panelBox.setOrientation(LinearLayout.VERTICAL);
        ov.panelBox.addView(hvac.buildBar(), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dockH));
        ov.panelH = dockH;
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dockH, Gravity.BOTTOM);
        dlp.leftMargin = g;
        dlp.rightMargin = g;
        dlp.bottomMargin = dp(12);
        outer.addView(ov.panelBox, dlp);
        extremeHud = new ExtremeHudView(this);
        extremeHud.setVisibility(View.GONE);
        outer.addView(extremeHud, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        addBatteryAlert(outer);
        applyDriveMode();
        if (Ufuk.enabled(this)) setupUfuk(outer);

        handler.postDelayed(ov.autoPlay, 10000);   // araç açılınca müzik kaldığı yerden çalar
        hvac.start();
        // telefon Bluetooth'a bağlanınca "Bluetooth bağlandı"
        btSay.start();
        Runnable btBoot = new Runnable() {
            @Override
            public void run() {
                if (music != null) btSay.checkAtBoot(music.bt());
            }
        };
        handler.postDelayed(btBoot, 15000);
        handler.postDelayed(btBoot, 40000);
        Drive.get(this).add(alerts.driveL);
        sendToCar = SendToCar.get(this);
        sendToCar.start();
        BtSource.watch(this);
        Speech.get(this).warm();
        // radar uyarısı her açılışta kapalı başlar (ekrandaki nokta kırmızı); ekran yeniden açılınca (kontak) da kapanır
        Drive.get(this).setRadar(false);
        try {
            getApplicationContext().registerReceiver(screenOn, new android.content.IntentFilter(Intent.ACTION_SCREEN_ON));
        } catch (Throwable t) {
            RxLog.w(t);
        }
        try {
            getApplicationContext().registerReceiver(voice.wheelKey, new android.content.IntentFilter("com.nwd.action.ACTION_KEY_VALUE"));
        } catch (Throwable t) {
            android.util.Log.e("RXSES", "tuş alıcısı", t);
        }
        try {
            registerReceiver(batteryReceiver, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        } catch (Throwable t) {
            RxLog.w(t);
        }

        FrameLayout root = new FrameLayout(this);
        root.addView(ufukHome != null ? outer : LeftBar.wrap(this, outer, LeftBar.LEXUS), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        View bootIntro = ufukHome == null ? new BootIntroView(this)
                : UfukVideoIntro.available(this) ? new UfukVideoIntro(this) : new UfukIntro(this);
        if (getIntent() == null || !getIntent().getBooleanExtra("demo", false))      // tanıtımda açılış yok
            root.addView(bootIntro, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        // Açılış animasyonu oynarken ağır verileri arka planda ön-yükle
        OfflineVoice.get(this).preload();
        Bg.run(new Runnable() {
            @Override
            public void run() {
                try { FuelActivity.ensureData(MainActivity.this); } catch (Throwable ignore) {}
                try { ParkActivity.ensureData(MainActivity.this); } catch (Throwable ignore) {}
            }
        });
        places.handleExtras(getIntent());
        if (getIntent() != null && getIntent().getBooleanExtra("demo", false) && getIntent().getBooleanExtra("demo_gauge", false))
            Demo.startGauge(this);
        else if (getIntent() != null && getIntent().getBooleanExtra("demo", false))
            Demo.start(this, getIntent().getStringExtra("demo_from"), getIntent().getStringExtra("demo_to"),
                    getIntent().getBooleanExtra("demo_drive", false));
        Perf.mark("ana ekran onCreate", tCreate);
    }

    /** Harita + navigasyon + üstteki "Nereye?" çubuğu. */
    private View buildMap() {
        map = new MapView(this, new MapView.Listener() {
            @Override
            public void positionMapMode(float left, float centerY) {
                View anchor = themeButton != null ? themeButton : gpsBadge;
                if (mapModeButton == null || anchor == null) return;
                int gap = dp(Theme.GAP);
                boolean fits = left >= 0 && left + mapModeButton.getWidth() + gap <= anchor.getLeft();
                float x = fits ? left : anchor.getLeft() - gap - mapModeButton.getWidth();
                float y = fits ? centerY - mapModeButton.getHeight() / 2f : gap;
                mapModeButton.setTranslationX(x - mapModeButton.getLeft());
                mapModeButton.setTranslationY(y - mapModeButton.getTop());
            }

            @Override
            public void onNavigate(double lat, double lon, String name) {
                nav.navigateTo(String.format(Locale.US, "%.6f,%.6f", lat, lon), name);
            }

            @Override
            public int coverBottom(View v) {
                return mapCover(v);
            }

            @Override
            public int coverRight(View v) {
                return mapCoverRight(v);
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
        ov.navHolder = new FrameLayout(this);
        ov.navHolder.addView(map, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(dp(Dims.SEARCH_W), dp(Dims.SEARCH_H), Gravity.TOP | Gravity.LEFT);
        slp.leftMargin = dp(16);
        slp.topMargin = dp(16);
        ov.srchBar = ov.searchPill();
        ov.navHolder.addView(ov.srchBar, slp);
        return ov.navHolder;
    }

    private boolean firstFrame;

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        BtSource.foreground(this, hasFocus);
        if (hasFocus && !firstFrame) {
            firstFrame = true;
            Perf.mark("ilk ekran görünür", Perf.now());
            Perf.mark("soğuk açılış (süreç başlangıcı → ilk ekran)", PerfMonitor.get(this).processStart);
            // ilk kare görünür (ön-yükleme onCreate içinde başlatıldı)
        }
    }

    /** Ana ekranın konumu: ayrı GPS kaydı yok, Drive'ın tek GPS dinleyicisinden gelir. */
    private final Drive.Listener gps = new Drive.Listener() {
        @Override
        public void onDrive(Drive d) {
            gpsBadge.update();
            if (extremeHud != null && extremeHud.getVisibility() == View.VISIBLE) extremeHud.invalidate();
            android.location.Location l = d.loc;
            if (l == null) return;
            lastLoc = l;
            if (map != null) map.setLocation(l);
            tiles.refresh(l);
        }
    };

    private SendToCar sendToCar;

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i != null && i.getBooleanExtra("demo", false) && i.getBooleanExtra("demo_gauge", false))
            Demo.startGauge(this);
        else if (i != null && i.getBooleanExtra("demo", false))
            Demo.start(this, i.getStringExtra("demo_from"), i.getStringExtra("demo_to"), i.getBooleanExtra("demo_drive", false));
        places.handleExtras(i);
    }

    /** Haritanın alt kısmında başka bir pencerenin kapattığı yükseklik (klima çubuğu düzenin içinde: yok). */
    int mapCover(View v) {
        return dockH + dp(12);   // yüzen klima dock'u haritanın altını kapatıyor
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
        // ~5 MB: "Nereye?" açılınca yeniden okunur (1 sn)
        if (level >= TRIM_MEMORY_RUNNING_LOW) NereyeActivity.dropIndex();
        // ses modeli (onlarca MB): bırakılır, sonraki komutta yeniden yüklenir
        if (level >= TRIM_MEMORY_RUNNING_CRITICAL) OfflineVoice.get(this).release();
    }


    void mediaKey(int code) {
        if (music != null && music.bluetoothKey(code)) return;
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code));
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code));
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumedHome = true;
        Ui.apply(this);
        Drive.get(this).add(gps);
        gpsBadge.start();
        Drive.askLocation(this);
        Drive dr = Drive.get(this);
        if (dr.loc != null && map != null) map.setLocation(dr.loc);
        if (music != null) music.start();
        if (dr.loc != null) tiles.refreshNow(dr.loc);
    }


    @Override
    protected void onPause() {
        super.onPause();
        resumedHome = false;
        gpsBadge.stop();
        BtSource.foreground(this, false);
        Drive.get(this).remove(gps);
        if (music != null) music.stop();
    }

    private final android.content.BroadcastReceiver screenOn = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context c, Intent i) {
            Drive.get(MainActivity.this).setRadar(false);
            if (map != null) map.invalidate();
        }
    };

    /**
     * Depolama (/sdcard) henüz bağlı değil: ör. fabrika ayarı kaydından ya da yavaş açılıştan hemen
     * sonra. Veri dosyaları orada; bağlanınca ekranı baştan kur (2 sn arayla, en çok 3 dk).
     */
    private void waitStorage(final int tries) {
        android.util.Log.i("RX", "depolama hazır değil, bekleniyor (" + tries + ")");
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) return;
                if (getExternalFilesDir(null) != null) {
                    android.util.Log.i("RX", "depolama bağlandı: ana ekran yeniden kuruluyor");
                    recreate();
                } else if (tries < 90) waitStorage(tries + 1);
            }
        }, 2000);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (current == this) current = null;
        if (fullAnim != null) fullAnim.cancel();
        handler.removeCallbacksAndMessages(null);   // bekleyen gecikmeli işler eski ekranı tutmasın
        hvac.stop();
        btSay.stop();
        Drive.get(this).remove(alerts.driveL);
        try {
            getApplicationContext().unregisterReceiver(screenOn);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        try {
            getApplicationContext().unregisterReceiver(voice.wheelKey);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        try {
            unregisterReceiver(batteryReceiver);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        voice.destroy();
        if (navCtl != null) navCtl.stop();
        if (music != null) music.releaseBluetooth();
        if (alerts.tone != null) alerts.tone.release();
    }


    // ---------------------------------------------------------------- hız sayfası
    private long lastMode;

    /**
     * Direksiyondaki MODE tuşu: Harita → Klima → Radyo → Harita.
     * Ünite aynı anda kendi kaynak değiştirmesini de yapabiliyor ve kendi ekranını açabiliyor;
     * kısa bir gecikmeyle açılan Ufuk sayfası en üstte kalır.
     */
    void modeKey() {
        if (Demo.running) return;
        long now = System.currentTimeMillis();
        if (now - lastMode < 400) return;           // aynı basışın kopyası
        lastMode = now;
        final boolean radio = RadioService.listener instanceof RadioActivity;
        final ClimateActivity climate = ClimateActivity.current;
        final Activity leave = radio ? (Activity) RadioService.listener : climate;
        final Class<?> next = radio ? MainActivity.class : climate != null ? RadioActivity.class : ClimateActivity.class;
        android.util.Log.i("RXSES", "MODE → " + next.getSimpleName());
        final Handler h = new Handler(getMainLooper());
        // Ünitenin kendi MODE kuralı tools/unite/KeyRuleConfig.xml ile kaldırıldı (docs/ufuk/README.md);
        // kural geri gelirse ünite ekran açar: 1,2 sn'de hâlâ önde değilsek bir kez daha dene.
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                bringFront(next, leave);
            }
        }, 60);
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!onTop(next)) {
                    android.util.Log.i("RXSES", "MODE: ünite ekranı üstte kaldı, tekrar öne alınıyor");
                    bringFront(next, null);
                }
            }
        }, 1200);
    }

    private static boolean onTop(Class<?> k) {
        if (k == ClimateActivity.class) return ClimateActivity.current != null;
        if (k == RadioActivity.class) return RadioService.listener instanceof RadioActivity;
        return resumedHome;
    }

    private void bringFront(Class<?> next, Activity leave) {
        try {
            Intent i = new Intent(this, next);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(i);
            overridePendingTransition(0, 0);
            if (leave != null && !leave.isFinishing()) leave.finish();
            if (next == MainActivity.class && ufukHome != null) ufukHome.back();
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    static volatile boolean resumedHome;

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
        // Ana ekranda geri tuşu sadece tam ekran haritadan (ufukta: menü / palet sayfasından) çıkar.
        if (ufukHome != null && ufukHome.back()) return;
        if (fullMap) setFullMap(false);
    }

    UfukHome ufukHome;

    /**
     * Ufuk tasarımı: eski yüzen kartlar, düğmeler ve klima dock'u kaldırılır; yerine haritanın üstünde
     * tek bir UfukHome görünümü gelir. Harita perspektifli zemin olur (UfukHome boyutlanınca ufuk yüksekliğini verir).
     */
    private void setupUfuk(FrameLayout outer) {
        View[] classic = {rightCol, mapModeButton, themeButton, tourButton, modeButton, gpsBadge, ov.panelBox, extremeHud};
        for (View v : classic) {
            if (v != null && v.getParent() == outer) outer.removeView(v);
        }
        if (ov.srchBar != null && ov.srchBar.getParent() instanceof android.view.ViewGroup)
            ((android.view.ViewGroup) ov.srchBar.getParent()).removeView(ov.srchBar);
        rightCol = null;
        extremeMode = false;
        if (map != null) map.setExtreme(false);
        ufukHome = new UfukHome(this);
        outer.addView(ufukHome, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        if (batteryAlert != null) batteryAlert.bringToFront();
        outer.setBackgroundColor(Ufuk.pal(this).ground);
        try {
            getWindow().setStatusBarColor(Ufuk.pal(this).skyTop);
            getWindow().setNavigationBarColor(Ufuk.pal(this).ground);
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    private View rightCol;
    private View mapModeButton;
    private View themeButton;
    private TextView tourButton;
    private TextView modeButton;
    private ExtremeHudView extremeHud;
    private View batteryAlert;
    private int batteryPct = 100;
    private boolean wasLowBattery;
    private boolean batteryFirstCheck = true;
    private boolean extremeMode;

    private final android.content.BroadcastReceiver batteryReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context c, Intent i) {
            if (i == null) return;
            int level = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
            int scale = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1);
            int status = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
            if (level < 0 || scale <= 0) return;
            int pct = (level * 100) / scale;
            boolean charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING
                    || status == android.os.BatteryManager.BATTERY_STATUS_FULL;
            boolean low = pct < 20 && !charging;
            batteryPct = pct;
            if (low && (batteryFirstCheck || !wasLowBattery)) {
                flashLowBattery();
            }
            wasLowBattery = low;
            batteryFirstCheck = false;
        }
    };

    private void addBatteryAlert(FrameLayout parent) {
        batteryAlert = new View(this) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.RectF rf = new android.graphics.RectF();

            @Override
            protected void onDraw(android.graphics.Canvas c) {
                float d = getResources().getDisplayMetrics().density;
                float w = getWidth(), h = getHeight();
                float rad = h * 0.5f;
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setColor(0xEB15090E);
                rf.set(2 * d, 2 * d, w - 2 * d, h - 2 * d);
                c.drawRoundRect(rf, rad, rad, p);
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(2f * d);
                p.setColor(0xFFEF4444);
                c.drawRoundRect(rf, rad, rad, p);

                String pctStr = "%" + batteryPct;
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setTypeface(Theme.bold());
                p.setTextSize(22 * d);
                p.setTextAlign(android.graphics.Paint.Align.LEFT);
                float tw = p.measureText(pctStr);
                float bw = 38 * d, nub = 4 * d, gap = 12 * d, bh = 22 * d;
                float totalW = bw + nub + gap + tw;
                float bx = (w - totalW) * 0.5f;
                float by = (h - bh) * 0.5f;

                // Batarya ikonu (tam ortalı)
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(2.2f * d);
                p.setColor(0xFFFCA5A5);
                rf.set(bx, by, bx + bw, by + bh);
                c.drawRoundRect(rf, 4 * d, 4 * d, p);
                p.setStyle(android.graphics.Paint.Style.FILL);
                rf.set(bx + bw, by + 6.5f * d, bx + bw + nub, by + bh - 6.5f * d);
                c.drawRoundRect(rf, 1.5f * d, 1.5f * d, p);
                p.setColor(0xFFEF4444);
                rf.set(bx + 4 * d, by + 4 * d, bx + 11 * d, by + bh - 4 * d);
                c.drawRoundRect(rf, 2 * d, 2 * d, p);

                android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
                float ty = h * 0.5f - (fm.ascent + fm.descent) * 0.5f;
                p.setColor(0xFFFFFFFF);
                c.drawText(pctStr, bx + bw + nub + gap, ty, p);
            }
        };
        batteryAlert.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(164), dp(64), Gravity.CENTER);
        parent.addView(batteryAlert, lp);
    }

    private void flashLowBattery() {
        if (batteryAlert == null) return;
        batteryAlert.invalidate();
        batteryAlert.setVisibility(View.VISIBLE);
        batteryAlert.bringToFront();
        for (int step = 0; step < 8; step++) {
            final boolean show = (step % 2 == 0);
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (batteryAlert != null) batteryAlert.setAlpha(show ? 1f : 0.15f);
                }
            }, step * 250L);
        }
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (batteryAlert != null) {
                    batteryAlert.setAlpha(1f);
                    batteryAlert.setVisibility(View.GONE);
                }
            }
        }, 2000L);
    }
    private static final int MAP_MODE_WIDTH = Dims.SEARCH_H;
    private GpsBadge gpsBadge;
    private int dockH;
    private boolean fullMap = true;
    private android.animation.ValueAnimator fullAnim;

    private void addMapModeButton(FrameLayout parent, int gap) {
        final int size = dp(Dims.SEARCH_H);
        mapModeButton = new View(this) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.RectF rf = new android.graphics.RectF();

            @Override
            protected void onDraw(android.graphics.Canvas c) {
                float d = getResources().getDisplayMetrics().density;
                float w = getWidth(), h = getHeight();
                float pw = 24f * d, ph = 18f * d;
                float l = (w - pw) * 0.5f, t = (h - ph) * 0.5f;
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(2f * d);
                p.setColor(0xFFE2E8F0);
                rf.set(l, t, l + pw, t + ph);
                c.drawRoundRect(rf, 4f * d, 4f * d, p);
                p.setStyle(android.graphics.Paint.Style.FILL);
                if (!fullMap) {
                    p.setColor(0xFF67E8F9);
                    rf.set(l + 3f * d, t + 3f * d, l + pw * 0.62f, t + ph - 3f * d);
                    c.drawRoundRect(rf, 2f * d, 2f * d, p);
                    p.setColor(0x99FFFFFF);
                    rf.set(l + pw * 0.70f, t + 3f * d, l + pw - 3f * d, t + ph - 3f * d);
                    c.drawRoundRect(rf, 2f * d, 2f * d, p);
                } else {
                    p.setColor(0xFF67E8F9);
                    rf.set(l + 3f * d, t + 3f * d, l + pw - 3f * d, t + ph - 3f * d);
                    c.drawRoundRect(rf, 2f * d, 2f * d, p);
                }
            }
        };
        mapModeButton.setContentDescription("Düzen değiştir");
        mapModeButton.setFocusable(true);
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(Theme.R_BTN));
        background.setColor(Theme.GLASS);
        background.setStroke(Math.max(1, dp(1)), Theme.STROKE);
        mapModeButton.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(Theme.GLASS_PRESSED), background, null));
        mapModeButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                setFullMap(!fullMap);
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.RIGHT);
        lp.topMargin = gap;
        lp.rightMargin = gap;
        parent.addView(mapModeButton, lp);
    }

    private void addThemeButton(FrameLayout parent, int gap) {
        final int size = dp(Dims.SEARCH_H);
        themeButton = new View(this) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.RectF rf = new android.graphics.RectF();

            @Override
            protected void onDraw(android.graphics.Canvas c) {
                float d = getResources().getDisplayMetrics().density;
                float w = getWidth(), h = getHeight();
                float cx = w * 0.5f, cy = h * 0.5f;
                boolean night = map != null && map.isNightMode();
                if (night) {
                    // Gece modundayken gündüze geçiş için güneş ikonu
                    p.setStyle(android.graphics.Paint.Style.FILL);
                    p.setColor(0xFFFBBF24);
                    c.drawCircle(cx, cy, 6.2f * d, p);
                    p.setStyle(android.graphics.Paint.Style.STROKE);
                    p.setStrokeWidth(2.2f * d);
                    p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4.0;
                        float r1 = 9.2f * d, r2 = 12.2f * d;
                        c.drawLine((float) (cx + Math.cos(a) * r1), (float) (cy + Math.sin(a) * r1),
                                (float) (cx + Math.cos(a) * r2), (float) (cy + Math.sin(a) * r2), p);
                    }
                } else {
                    // Gündüz modundayken geceye geçiş için ay ikonu
                    p.setStyle(android.graphics.Paint.Style.FILL);
                    p.setColor(0xFFE2E8F0);
                    int sc = c.saveLayer(0, 0, w, h, null);
                    c.drawCircle(cx - 1.5f * d, cy, 10.5f * d, p);
                    p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR));
                    c.drawCircle(cx + 4.5f * d, cy - 3.5f * d, 8.8f * d, p);
                    p.setXfermode(null);
                    c.restoreToCount(sc);
                }
            }
        };
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Theme.R_BTN));
        bg.setColor(Theme.GLASS);
        bg.setStroke(Math.max(1, dp(1)), Theme.STROKE);
        themeButton.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(Theme.GLASS_PRESSED), bg, null));
        themeButton.setContentDescription("Harita gündüz/gece");
        themeButton.setFocusable(true);
        themeButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (map == null) return;
                boolean next = !map.isNightMode();
                map.setNightMode(next);
                prefs.edit().putBoolean("map_night", next).apply();
                themeButton.invalidate();
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.RIGHT);
        lp.topMargin = gap;
        lp.rightMargin = 2 * gap + dp(96);
        parent.addView(themeButton, lp);
    }

    private void addTourButton(FrameLayout parent, int gap) {
        tourButton = new TextView(this);
        tourButton.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dp(19));
        tourButton.setTypeface(Theme.medium());
        tourButton.setGravity(Gravity.CENTER);
        tourButton.setPadding(dp(16), 0, dp(16), 0);
        tourButton.setFocusable(true);
        styleTourButton(prefs.getBoolean("audio_tour", false));
        tourButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !prefs.getBoolean("audio_tour", false);
                prefs.edit().putBoolean("audio_tour", next).apply();
                styleTourButton(next);
                UfukToast.makeText(MainActivity.this,
                        next ? "Gizli Rehber aktif" : "Gizli Rehber pasif",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, dp(44), Gravity.BOTTOM | Gravity.RIGHT);
        lp.bottomMargin = dockH + dp(24);
        lp.rightMargin = gap;
        parent.addView(tourButton, lp);
    }

    private void addModeButton(FrameLayout parent, int gap) {
        modeButton = new TextView(this);
        modeButton.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dp(19));
        modeButton.setTypeface(Theme.medium());
        modeButton.setGravity(Gravity.CENTER);
        modeButton.setPadding(dp(16), 0, dp(16), 0);
        modeButton.setFocusable(true);
        styleModeButton(extremeMode);
        modeButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                extremeMode = !extremeMode;
                prefs.edit().putBoolean("extreme_mode", extremeMode).apply();
                applyDriveMode();
                UfukToast.makeText(MainActivity.this,
                        extremeMode ? "Sürüş Modu: Extreme (Kinetic Monolith)" : "Sürüş Modu: Daily",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, dp(44), Gravity.BOTTOM | Gravity.RIGHT);
        lp.bottomMargin = dockH + dp(24);
        lp.rightMargin = gap + dp(172);
        parent.addView(modeButton, lp);
    }

    private void styleModeButton(boolean on) {
        if (modeButton == null) return;
        modeButton.setText(on ? "Mod: Extreme" : "Mod: Daily");
        modeButton.setTextColor(on ? 0xFF67E8F9 : Theme.TXT2);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Theme.R_BTN));
        bg.setColor(on ? 0xCC0A1F2C : Theme.GLASS);
        bg.setStroke(Math.max(1, dp(1)), on ? 0xFF67E8F9 : Theme.STROKE);
        modeButton.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(Theme.GLASS_PRESSED), bg, null));
    }

    void invalidateExtremeHud() {
        if (extremeHud != null && extremeHud.getVisibility() == View.VISIBLE) extremeHud.invalidate();
    }

    private void applyDriveMode() {
        styleModeButton(extremeMode);
        if (extremeHud != null) {
            extremeHud.setVisibility(extremeMode ? View.VISIBLE : View.GONE);
            extremeHud.invalidate();
        }
        int dailyVis = extremeMode ? View.GONE : View.VISIBLE;
        if (ov.panelBox != null) ov.panelBox.setVisibility(dailyVis);
        if (ov.srchBar != null) ov.srchBar.setVisibility(extremeMode ? View.GONE : (ov.navigating ? View.GONE : View.VISIBLE));
        if (mapModeButton != null) mapModeButton.setVisibility(dailyVis);
        if (themeButton != null) themeButton.setVisibility(dailyVis);
        if (gpsBadge != null) gpsBadge.setVisibility(dailyVis);
        if (rightCol != null) rightCol.setVisibility(extremeMode ? View.GONE : (fullMap ? View.GONE : View.VISIBLE));
        if (modeButton != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) modeButton.getLayoutParams();
            lp.bottomMargin = extremeMode ? dp(16) : (dockH + dp(24));
            modeButton.setLayoutParams(lp);
            modeButton.bringToFront();
        }
        if (tourButton != null) {
            tourButton.setVisibility(dailyVis);
        }
        if (map != null) {
            map.setExtreme(extremeMode);
            map.setNightMode(extremeMode || prefs.getBoolean("map_night", Theme.DARK_MAP));
        }
    }

    private void styleTourButton(boolean on) {
        if (tourButton == null) return;
        tourButton.setText(on ? "Rehber: Açık" : "Rehber: Kapalı");
        tourButton.setTextColor(on ? 0xFF6EE7B7 : Theme.TXT2);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Theme.R_BTN));
        bg.setColor(on ? 0xCC0D2E25 : Theme.GLASS);
        bg.setStroke(Math.max(1, dp(1)), on ? 0xFF34D399 : Theme.STROKE);
        tourButton.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(Theme.GLASS_PRESSED), bg, null));
    }

    /**
     * Sağ sütunun haritayı kapattığı genişlik, sütunun ekrandaki gerçek yerinden ölçülür
     * (kayma animasyonu sırasında da doğru). Sütun henüz yerleşmediyse tasarım genişliği.
     */
    int mapCoverRight(View v) {
        if (rightCol == null || rightCol.getVisibility() != View.VISIBLE) return 0;
        int gap = dp(Theme.GAP);
        if (rightCol.getWidth() == 0) return dp(Dims.RIGHT_COL_W) + 2 * gap;
        float left = rightCol.getLeft() + rightCol.getTranslationX() - v.getLeft();
        return Math.max(0, Math.round(v.getWidth() - left + gap));
    }

    /** Sağ sütun gizlenince harita bütün genişliği kullanır. */
    private void setFullMap(boolean on) {
        if (rightCol == null || map == null) return;
        fullMap = on;
        if (mapModeButton != null) mapModeButton.invalidate();
        if (fullAnim != null) fullAnim.cancel();
        final float from = rightCol.getVisibility() == View.VISIBLE ? 1f - rightCol.getTranslationX() / Math.max(1, rightCol.getWidth() + dp(Theme.GAP)) : 0f;
        final float to = on ? 0f : 1f;
        rightCol.setVisibility(View.VISIBLE);
        fullAnim = android.animation.ValueAnimator.ofFloat(from, to);
        fullAnim.setDuration(260);
        fullAnim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        fullAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator va) {
                float k = (float) va.getAnimatedValue();
                rightCol.setTranslationX((1f - k) * (rightCol.getWidth() + dp(Theme.GAP)));
                rightCol.setAlpha(0.3f + 0.7f * k);
                if (k == 0f && to == 0f) rightCol.setVisibility(View.GONE);
                map.invalidate();
            }
        });
        fullAnim.start();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        Drive.get(this).start();
        String tgTok = prefs.getString("tg_bot_token", "").trim();
        if (!tgTok.isEmpty()) BotService.ensure(this);
        if (code == 78 && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            voice.listen();
        }
    }
}
