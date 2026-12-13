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
        return Typeface.create("sans-serif", Typeface.NORMAL);
    }

    @Override
    protected void onCreate(Bundle b) {
        Perf.start();
        final long tCreate = Perf.now();
        // ölçüm altyapısı (Performans sayfası): kare süreleri, CPU/bellek örnekleri, çökme kaydı
        PerfMonitor.get(this).start(getApplication());
        PerfMonitor.get(this).watch(this);
        super.onCreate(b);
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
        gpsBadge = new GpsBadge(this);
        FrameLayout.LayoutParams gpsLp = new FrameLayout.LayoutParams(dp(96), dp(Dims.SEARCH_H), Gravity.TOP | Gravity.RIGHT);
        gpsLp.topMargin = g;
        gpsLp.rightMargin = g;
        outer.addView(gpsBadge, gpsLp);
        map.setNightMode(prefs.getBoolean("map_night", Theme.DARK_MAP));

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
        sendToCar = new SendToCar(this);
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

        setContentView(LeftBar.wrap(this, outer, LeftBar.LEXUS));
        places.handleExtras(getIntent());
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
            // ekran çizildikten sonra: ses modeli arka planda açılsın, ilk sesli komut beklemesin
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    OfflineVoice.get(MainActivity.this).preload();
                }
            }, 4000);
        }
    }

    /** Ana ekranın konumu: ayrı GPS kaydı yok, Drive'ın tek GPS dinleyicisinden gelir. */
    private final Drive.Listener gps = new Drive.Listener() {
        @Override
        public void onDrive(Drive d) {
            gpsBadge.update();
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
        if (fullAnim != null) fullAnim.cancel();
        handler.removeCallbacksAndMessages(null);   // bekleyen gecikmeli işler eski ekranı tutmasın
        hvac.stop();
        btSay.stop();
        if (sendToCar != null) sendToCar.stop();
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
        voice.destroy();
        if (navCtl != null) navCtl.stop();
        if (music != null) music.releaseBluetooth();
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
        // Ana ekranda geri tuşu sadece tam ekran haritadan çıkar.
        if (fullMap) setFullMap(false);
    }

    private View rightCol;
    private View mapModeButton;
    private View themeButton;
    private TextView tourButton;
    private LinearLayout layoutMenu;
    private View layoutOptSplit, layoutOptFull;
    private static final int MAP_MODE_WIDTH = Dims.SEARCH_H;
    private GpsBadge gpsBadge;
    private int dockH;
    private boolean fullMap = true;
    private android.animation.ValueAnimator fullAnim;

    private void addMapModeButton(final FrameLayout parent, final int gap) {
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
        mapModeButton.setContentDescription("Düzen seçici");
        mapModeButton.setFocusable(true);
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(Theme.R_BTN));
        background.setColor(Theme.GLASS);
        background.setStroke(Math.max(1, dp(1)), Theme.STROKE);
        mapModeButton.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(Theme.GLASS_PRESSED), background, null));
        mapModeButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleLayoutMenu(parent, gap);
            }
        });
        mapModeButton.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                hideLayoutMenu();
                setFullMap(!fullMap);
                return true;
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.RIGHT);
        lp.topMargin = gap;
        lp.rightMargin = gap;
        parent.addView(mapModeButton, lp);
    }

    private void toggleLayoutMenu(FrameLayout parent, int gap) {
        if (layoutMenu != null && layoutMenu.getVisibility() == View.VISIBLE) {
            hideLayoutMenu();
            return;
        }
        if (layoutMenu == null) {
            layoutMenu = new LinearLayout(this);
            layoutMenu.setOrientation(LinearLayout.HORIZONTAL);
            layoutMenu.setPadding(dp(10), dp(10), dp(10), dp(10));
            GradientDrawable mbg = new GradientDrawable();
            mbg.setCornerRadius(dp(Theme.R_CARD));
            mbg.setColor(0xEB0F1724);
            mbg.setStroke(Math.max(1, dp(1)), Theme.STROKE);
            layoutMenu.setBackground(mbg);

            layoutOptSplit = makeLayoutOption(false, "3/4 + Medya");
            layoutOptFull = makeLayoutOption(true, "Tam Harita");
            LinearLayout.LayoutParams op1 = new LinearLayout.LayoutParams(dp(132), dp(82));
            op1.rightMargin = dp(8);
            LinearLayout.LayoutParams op2 = new LinearLayout.LayoutParams(dp(132), dp(82));
            layoutMenu.addView(layoutOptSplit, op1);
            layoutMenu.addView(layoutOptFull, op2);

            FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT);
            mlp.topMargin = 2 * gap + dp(Dims.SEARCH_H);
            mlp.rightMargin = 2 * gap + dp(96);
            parent.addView(layoutMenu, mlp);
        }
        styleLayoutOptions();
        layoutMenu.setVisibility(View.VISIBLE);
        layoutMenu.bringToFront();
    }

    private void hideLayoutMenu() {
        if (layoutMenu != null) layoutMenu.setVisibility(View.GONE);
    }

    private View makeLayoutOption(final boolean isFull, final String label) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(8), dp(8), dp(8), dp(8));

        View preview = new View(this) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.RectF rf = new android.graphics.RectF();

            @Override protected void onDraw(android.graphics.Canvas c) {
                float d = getResources().getDisplayMetrics().density;
                float w = getWidth(), h = getHeight();
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(1.5f * d);
                p.setColor(0x88CBD5E1);
                rf.set(2 * d, 2 * d, w - 2 * d, h - 2 * d);
                c.drawRoundRect(rf, 4 * d, 4 * d, p);
                p.setStyle(android.graphics.Paint.Style.FILL);
                boolean active = (fullMap == isFull);
                p.setColor(active ? 0xFF67E8F9 : 0x6694A3B8);
                if (isFull) {
                    rf.set(5 * d, 5 * d, w - 5 * d, h - 5 * d);
                    c.drawRoundRect(rf, 2 * d, 2 * d, p);
                } else {
                    rf.set(5 * d, 5 * d, w * 0.65f, h - 5 * d);
                    c.drawRoundRect(rf, 2 * d, 2 * d, p);
                    p.setColor(active ? 0xCCFFFFFF : 0x4494A3B8);
                    rf.set(w * 0.70f, 5 * d, w - 5 * d, h - 5 * d);
                    c.drawRoundRect(rf, 2 * d, 2 * d, p);
                }
            }
        };
        box.addView(preview, new LinearLayout.LayoutParams(dp(64), dp(36)));

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Theme.TXT1);
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dp(15));
        tv.setTypeface(Theme.medium());
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(6);
        box.addView(tv, tlp);

        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                hideLayoutMenu();
                setFullMap(isFull);
            }
        });
        return box;
    }

    private void styleLayoutOptions() {
        styleOneLayoutOpt(layoutOptSplit, !fullMap);
        styleOneLayoutOpt(layoutOptFull, fullMap);
    }

    private void styleOneLayoutOpt(View v, boolean active) {
        if (v == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Theme.R_BTN));
        bg.setColor(active ? 0x3367E8F9 : 0x18FFFFFF);
        bg.setStroke(Math.max(1, dp(active ? 2 : 1)), active ? 0xFF67E8F9 : 0x33FFFFFF);
        v.setBackground(bg);
        v.invalidate();
        if (v instanceof LinearLayout && ((LinearLayout) v).getChildCount() > 0) {
            ((LinearLayout) v).getChildAt(0).invalidate();
        }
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
                android.widget.Toast.makeText(MainActivity.this,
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
        styleLayoutOptions();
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
        if (code == 78 && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            voice.listen();
        }
    }
}
