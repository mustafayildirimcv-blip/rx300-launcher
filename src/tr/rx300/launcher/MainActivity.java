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
    private SharedPreferences prefs;
    private OemConsole oem;
    private TextView speedText;
    private ModeKey defogKey, defrostKey;
    private TextView musicTitle, musicArtist;
    private View navCard;
    private TextView defogBtn, defrostBtn, modeStatus, homeBtn, workBtn;
    private volatile long clockOffset;
    private android.location.Location lastLoc;
    private ClimateMacro macro;
    private long lastMapLaunch;

    private Climate climate;
    private LinearLayout voltRow;
    private TextView voltText;
    private VoltBar voltBar;
    private final Handler handler = new Handler();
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
    static final int CARD_LINE = 0xFF242A31;
    static final int MUTED = 0xFF8B939E;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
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
                    goTo(key);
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
        MapSlot nav = new MapSlot(this);
        navCard = nav;
        nav.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (freeform()) embedMap(true);
                else openNav();
            }
        });
        nav.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                assignNav();
                return true;
            }
        });
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        np.topMargin = dp(8);
        np.bottomMargin = dp(8);
        np.rightMargin = dp(10);
        np.leftMargin = dp(8);
        navHolder = new FrameLayout(this);
        navHolder.addView(nav, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        top.addView(navHolder, np);
        outer.addView(top, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---------------- alt klima paneli (haritanın üstünde duran ayrı pencere)
        panelBox = new LinearLayout(this);
        panelBox.setOrientation(LinearLayout.VERTICAL);
        panelBox.setBackgroundColor(C);
        View line = new View(this);
        line.setBackgroundColor(OemConsole.LINE);
        panelBox.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        oem = new OemConsole(this);
        panelBox.addView(oem, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(204)));
        panelH = dp(204) + Math.max(1, dp(1));
        expBtn = new ExpandBtn(this);
        expBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setPanel(!panelShown, true);
            }
        });
        overlayMode = canOverlay();
        if (overlayMode) {
            addOverlays();
        } else {
            outer.addView(panelBox, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, panelH));
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM | Gravity.LEFT);
            bp.leftMargin = dp(12);
            bp.bottomMargin = dp(12);
            navHolder.addView(expBtn, bp);
            // pencere izni yoksa (telefon): Nereye? çubuğu haritanın sol üstünde, düzen içinde
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(dp(300), dp(56), Gravity.TOP | Gravity.LEFT);
            slp.leftMargin = dp(16);
            slp.topMargin = dp(16);
            navHolder.addView(searchPill(), slp);
        }
        handler.postDelayed(autoHide, 60000);
        handler.postDelayed(autoPlay, 10000);
        NavTurn.init(this); // Navit dönüş bilgisi (seyir sayfasındaki kart için) // araç açılınca Spotify kaldığı yerden çalar // ilk 1 dakikadan sonra klima kendiliğinden gizlenir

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
                if (st != null && st.valid && !st.power && !st.frontDefog && !st.rearDefog && activeMode != null && !macro.busy()) {
                    activeMode.setLit(false);
                    activeMode.setStatus(null);
                    activeMode = null;
                }
            }
        });
        oem.setClimate(climate);
        oem.roadInfo.setVisibility(View.INVISIBLE);
        oem.badge.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                radarDialog();
                return true;
            }
        });
        Drive.get(this).add(driveL);
        try {
            getApplicationContext().registerReceiver(wheelKey, new android.content.IntentFilter("com.nwd.action.ACTION_KEY_VALUE"));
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

    /** Navigasyon kartı: hafif yol çizgili koyu mavi zemin, büyük ok, başlık. */
    final class NavCard extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Drawable arrow;
        private boolean down;

        NavCard(Context c) {
            super(c);
            setClickable(true);
            arrow = getResources().getDrawable(getResources().getIdentifier("ic_nav", "drawable", getPackageName()), null);
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            down = isPressed();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), rad = dp(20);
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.LinearGradient(0, 0, w, h,
                    down ? 0xFF1E3A5C : 0xFF14273D, down ? 0xFF0F1C2B : 0xFF0C1622, android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            c.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            // soyut yol çizgileri
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0x14FFFFFF);
            p.setStrokeWidth(dp(10));
            android.graphics.Path road = new android.graphics.Path();
            road.moveTo(w * 0.05f, h * 1.05f);
            road.cubicTo(w * 0.35f, h * 0.70f, w * 0.40f, h * 0.35f, w * 0.75f, h * 0.30f);
            road.cubicTo(w * 0.95f, h * 0.27f, w * 1.0f, h * 0.10f, w * 1.05f, -h * 0.05f);
            c.drawPath(road, p);
            p.setStrokeWidth(dp(5));
            p.setColor(0x0FFFFFFF);
            c.drawLine(w * 0.55f, -10, w * 0.30f, h + 10, p);
            c.drawLine(0, h * 0.62f, w, h * 0.48f, p);
            p.setStrokeWidth(dp(3));
            c.drawLine(w * 0.85f, -10, w * 0.70f, h + 10, p);
            // rota
            p.setColor(0xFF4DA3FF);
            p.setStrokeWidth(dp(6));
            android.graphics.Path route = new android.graphics.Path();
            route.moveTo(w * 0.62f, h * 0.78f);
            route.cubicTo(w * 0.66f, h * 0.55f, w * 0.70f, h * 0.42f, w * 0.80f, h * 0.34f);
            c.drawPath(route, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(w * 0.80f, h * 0.34f, dp(9), p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(w * 0.80f, h * 0.34f, dp(4), p);
            c.restore();
            // kenar
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, dp(1)));
            p.setColor(0xFF22364D);
            r.inset(0.5f, 0.5f);
            c.drawRoundRect(r, rad, rad, p);
            // ok + yazılar
            int s = dp(44);
            arrow.setBounds(dp(32), (int) h - dp(32) - s - dp(84), dp(32) + s, (int) h - dp(32) - dp(84));
            arrow.draw(c);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 30, getResources().getDisplayMetrics()));
            c.drawText("Navigasyon", dp(32), h - dp(32) - dp(40), p);
            p.setColor(0xFF9FB4CC);
            p.setTypeface(light());
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 18, getResources().getDisplayMetrics()));
            c.drawText(prefs.getString("navName", "Organic Maps"), dp(32), h - dp(32), p);
        }
    }

    static Drawable background(Context c) {
        return new android.graphics.drawable.ColorDrawable(BG);
    }

    private TextView makeTile(final int i) {
        TextView t = new TextView(this);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(0xFFC9CED6);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setTypeface(light());
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setText(label(i));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, rounded(TILE_PRESSED, TILE_PRESSED));
        s.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        t.setBackground(s);
        int ic = getResources().getIdentifier(ICON[i], "drawable", getPackageName());
        if (ic != 0) {
            Drawable dr = getResources().getDrawable(ic, null);
            dr.setBounds(0, 0, dp(46), dp(46));
            t.setCompoundDrawables(null, dr, null, null);
            t.setCompoundDrawablePadding(dp(4));
        }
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
        return t;
    }

    private final android.location.LocationListener gps = new android.location.LocationListener() {
        @Override
        public void onLocationChanged(android.location.Location l) {
            lastLoc = l;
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

        @Override
        public void onStatusChanged(String p, int s, Bundle b) {
        }

        @Override
        public void onProviderEnabled(String p) {
        }

        @Override
        public void onProviderDisabled(String p) {
        }
    };

    // ---------------------------------------------------------------- yol, hız sınırı, radar
    private double lastCamWarned = -1;
    private int camStage;
    private android.media.ToneGenerator tone;

    private boolean radarOn() {
        return prefs.getBoolean("radar", false);
    }

    private final Drive.Listener driveL = new Drive.Listener() {
        @Override
        public void onDrive(Drive d) {
            showRoad(d.road, (int) Math.round(d.kmh));
            tunnelMode(d);
        }
    };

    // ---------------------------------------------------------------- tünel modu
    private boolean tunnelAuto;
    private long tunnelLastIn, tunnelSentAt;

    /** Tünele girince iç havaya geçer, çıktıktan 30 sn sonra dış havaya döner (sadece kendisi açtıysa). */
    private void tunnelMode(Drive d) {
        if (climate == null || macro == null || macro.busy()) return;
        Climate.State st = climate.last;
        if (st == null || !st.valid || !st.power) {
            tunnelAuto = false;
            return;
        }
        long now = System.currentTimeMillis();
        boolean in = d.road != null && d.road.tunnel && d.kmh > 15;
        if (tunnelAuto && !st.recirc && now - tunnelSentAt > 4000) {
            tunnelAuto = false; // sürücü elle dış havaya aldı
            return;
        }
        if (in) {
            tunnelLastIn = now;
            if (!tunnelAuto && !st.recirc && now - tunnelSentAt > 4000) {
                climate.send(Climate.RECIRC, 0);
                tunnelAuto = true;
                tunnelSentAt = now;
                android.util.Log.i("RXYOL", "tünel: iç hava açıldı");
            }
        } else if (tunnelAuto && now - tunnelLastIn > 30000) {
            if (st.recirc) climate.send(Climate.RECIRC, 0);
            tunnelAuto = false;
            tunnelSentAt = now;
            android.util.Log.i("RXYOL", "tünel: dış havaya dönüldü");
        }
    }

    private void showRoad(RoadIndex.Result r, int kmh) {
        if (oem == null || oem.badge == null) return;
        if (r == null) {
            oem.badge.set(-1, false, false, kmh);
            oem.roadInfo.set("", "", OemConsole.DIM);
            return;
        }
        oem.badge.set(r.limit, r.estimated, r.conditional, kmh);
        String info = "";
        int col = OemConsole.DIM;
        if (r.camDist >= 0) {
            info = "RADAR " + (int) (Math.round(r.camDist / 10.0) * 10) + " m" + (r.camLimit > 0 && r.camLimit < 255 ? " · " + r.camLimit : "");
            col = RoadViews.AMBER;
            if (lastCamWarned < 0 || r.camDist > lastCamWarned + 200) {
                // yeni radar: hemen bip + sesli uyarı
                beep();
                say("Radar, " + (int) (Math.round(r.camDist / 50.0) * 50) + " metre" + (r.camLimit > 0 && r.camLimit < 255 ? ", sınır " + r.camLimit : ""));
                camStage = 1;
            } else if (camStage == 1 && r.camDist < 300) {
                beep();
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        beep();
                    }
                }, 400);
                camStage = 2;
            }
            lastCamWarned = r.camDist;
        } else {
            lastCamWarned = -1;
            if (r.nextLimit > 0) {
                info = (int) (Math.round(r.nextDist / 50.0) * 50) + " m → " + (r.nextLimit == 255 ? "sınırsız" : String.valueOf(r.nextLimit));
                col = r.nextLimit < r.limit || r.limit == 255 ? RoadViews.AMBER : OemConsole.ACC;
            } else if (r.tunnel) {
                info = "TÜNEL";
            } else if (r.conditional) {
                info = "saatli sınır";
                col = RoadViews.AMBER;
            }
        }
        oem.roadInfo.set(r.label(), info, col);
    }

    private void beep() {
        try {
            if (tone == null) tone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 80);
            tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 300);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
    }

    private final Runnable blinkTick = new Runnable() {
        @Override
        public void run() {
            if (oem != null && oem.badge != null) oem.badge.tick();
            handler.postDelayed(this, 500);
        }
    };

    private void radarDialog() {
        final boolean on = radarOn();
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Radar uyarısı")
                .setMessage("Sabit radarlar OpenStreetMap verisinden gelir ve eksik olabilir.\n\n"
                        + "Almanya'da sürüş sırasında radar uyarısı veren bir uygulamayı çalıştırmak StVO §23 (1c) ile yasaktır; "
                        + "para cezası ve ceza puanı riski sana aittir.\n\nŞu an: " + (on ? "AÇIK" : "KAPALI"))
                .setPositiveButton(on ? "Kapat" : "Aç", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        prefs.edit().putBoolean("radar", !on).apply();
                    }
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    private void startGps() {
        try {
            android.location.LocationManager lm = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
            android.location.Location l = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
            if (l != null) lastLoc = l;
            lm.requestLocationUpdates(android.location.LocationManager.GPS_PROVIDER, 1000, 0, gps);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
    }

    private void stopGps() {
        try {
            ((android.location.LocationManager) getSystemService(LOCATION_SERVICE)).removeUpdates(gps);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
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
                    if (key != null) goTo(key);
                    else navigateTo(ll, nm == null ? "Hedef" : nm, nm == null ? ll : nm);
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

    private TextView placeButton(String icon, String title, final String key) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(18), 0, dp(12), 0);
        StateListDrawable s = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(0xFF2E3238);
        dn.setCornerRadius(dp(16));
        GradientDrawable nm = new GradientDrawable();
        nm.setColor(0xFF22272E);
        nm.setCornerRadius(dp(16));
        s.addState(new int[]{android.R.attr.state_pressed}, dn);
        s.addState(new int[]{}, nm);
        t.setBackground(s);
        Drawable d = getResources().getDrawable(getResources().getIdentifier(icon, "drawable", getPackageName()), null).mutate();
        d.setBounds(0, 0, dp(32), dp(32));
        t.setCompoundDrawables(d, null, null, null);
        t.setCompoundDrawablePadding(dp(14));
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goTo(key);
            }
        });
        t.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                savePlaceFromClipboard(key);
                return true;
            }
        });
        return t;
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

    private static final String HOME_ADDR = Places.HOME_ADDR;
    private static final String WORK_ADDR = Places.WORK_ADDR;

    // koordinatlar Places.java dosyasından
    private static final String HOME_LL = Places.HOME_LL;
    private static final String WORK_LL = Places.WORK_LL;

    static final String NAVIT = "org.navitproject.navit";

    /** Harita uygulaması olarak Navit mi kullanılıyor? (seçilmişse ya da seçim yokken kuruluysa) */
    private boolean useNavit() {
        boolean navit = getPackageManager().getLaunchIntentForPackage(NAVIT) != null;
        String p = prefs.getString("navPkg", null);
        // seçilen uygulama gerçekten kuruluysa onu kullan; değilse kurulu olana düş
        if (p != null && getPackageManager().getLaunchIntentForPackage(p) != null) return p.equals(NAVIT);
        if (navit) return true;
        return false;
    }

    private void goTo(final String key) {
        if (SpeedActivity.current != null) {
            // hız sayfası açıksa önce kapat, yoksa harita penceresi onun üstüne biner
            SpeedActivity.current.finish();
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    goTo(key);
                }
            }, 600);
            return;
        }
        String name = key.equals("ev") ? "Ev" : "İş";
        String dest = prefs.getString("place_" + key, key.equals("ev") ? HOME_LL : WORK_LL);
        navigateTo(dest, name, key.equals("ev") ? HOME_ADDR : WORK_ADDR);
    }

    /** Koordinata (lat,lon) rota başlat: Navit varsa Navit, yoksa Organic Maps + AutoStart. */
    void navigateTo(final String dest, final String name, final String addr) {
        if (SpeedActivity.current != null) {
            SpeedActivity.current.finish();
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    navigateTo(dest, name, addr);
                }
            }, 600);
            return;
        }
        if (lastLoc == null) {
            Drive d = Drive.get(this);
            if (d.loc != null) lastLoc = d.loc;
        }
        String url;
        try {
            if (dest == null) {
                url = "geo:0,0?q=" + java.net.URLEncoder.encode(addr, "UTF-8").replace("+", "%20");
            } else {
                // Hedefi işaretle; "Rota" ve "Başlat" düğmelerine AutoStart basar.
                // (om://route başlangıç noktasıyla açılınca sadece önizleme olur, navigasyon başlamaz.)
                url = "om://map?v=1&ll=" + dest + "&n=" + java.net.URLEncoder.encode(name, "UTF-8") + "&z=16";
            }
        } catch (Exception e) {
            return;
        }
        boolean navit = useNavit();
        if (navit) url = "google.navigation:q=" + dest; // Navit bu bağlantıyla navigasyonu doğrudan başlatır
        Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
        String pkg = navit ? NAVIT : null;
        if (!navit) for (String k : new String[]{"app.organicmaps.web", "app.organicmaps"}) {
            if (getPackageManager().getLaunchIntentForPackage(k) != null) {
                pkg = k;
                break;
            }
        }
        if (pkg != null) i.setPackage(pkg);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        lastMapLaunch = System.currentTimeMillis();
        if (!navit) AutoStart.arm();
        try {
            if (freeform() && navCard != null && navCard.getWidth() > 0) {
                int[] xy = new int[2];
                navCard.getLocationOnScreen(xy);
                android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
                o.setLaunchBounds(new android.graphics.Rect(xy[0], xy[1], xy[0] + navCard.getWidth(), xy[1] + navCard.getHeight()));
                try {
                    android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 5);
                } catch (Throwable ignored) {
                    RxLog.w(ignored);
                }
                startActivity(i, o.toBundle());
            } else {
                startActivity(i);
            }
        } catch (Throwable t) {
            // ilk tercih açılamadıysa Navit'i dene
            if (!navit && getPackageManager().getLaunchIntentForPackage(NAVIT) != null) {
                try {
                    Intent ni = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=" + dest));
                    ni.setPackage(NAVIT);
                    ni.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(ni);
                    return;
                } catch (Throwable ignored) {
                    RxLog.w(ignored);
                }
            }
            Toast.makeText(this, "Navigasyon uygulaması açılamadı (Navit ya da Organic Maps kurulu mu?)", Toast.LENGTH_LONG).show();
        }
    }

    private OemConsole.ModeView activeMode;

    private void runMode(ClimateMacro.Target t, final OemConsole.ModeView k) {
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
        return dp(76);
    }

    private LinearLayout.LayoutParams cell() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(60), dp(50));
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

    // ---------------------------------------------------------------- klima paneli aç / kapa
    private LinearLayout panelBox;
    private FrameLayout navHolder;
    private ExpandBtn expBtn;
    private boolean panelShown = true, overlayMode, overlaysUp;
    private int panelH;
    private android.view.WindowManager wm;
    private android.view.WindowManager.LayoutParams panelLp, btnLp;
    private android.animation.ValueAnimator btnAnim;

    private final Runnable autoHide = new Runnable() {
        @Override
        public void run() {
            setPanel(false, false);
        }
    };

    private boolean canOverlay() {
        try {
            return android.provider.Settings.canDrawOverlays(this);
        } catch (Throwable t) {
            return false;
        }
    }

    private int btnY(boolean shown) {
        // kapalıyken Navit'in sol alttaki hız kartının hemen üstünde durur
        return shown ? panelH + dp(18) : dp(142);
    }

    private void addOverlays() {
        try {
            wm = (android.view.WindowManager) getSystemService(WINDOW_SERVICE);
            int type = android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
            int fl = android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            panelLp = new android.view.WindowManager.LayoutParams(android.view.WindowManager.LayoutParams.MATCH_PARENT, panelH, type, fl, android.graphics.PixelFormat.TRANSLUCENT);
            panelLp.gravity = Gravity.BOTTOM | Gravity.LEFT;
            panelLp.setTitle("rx-klima");
            wm.addView(panelBox, panelLp);
            btnLp = new android.view.WindowManager.LayoutParams(dp(56), dp(56), type, fl, android.graphics.PixelFormat.TRANSLUCENT);
            btnLp.gravity = Gravity.BOTTOM | Gravity.LEFT;
            btnLp.x = RAIL_W() + dp(20);
            btnLp.y = btnY(panelShown);
            btnLp.setTitle("rx-genislet");
            wm.addView(expBtn, btnLp);
            overlaysUp = true;
            addMusicBar();
            addSearchBar();
        } catch (Throwable t) {
            android.util.Log.e("RXUI", "üst pencere eklenemedi", t);
            overlayMode = false;
        }
    }

    /** Ana ekran görünmez olunca (tam ekran uygulama açılınca) üst pencereler de saklanır. */
    private void overlaysVisible(boolean v) {
        if (!overlaysUp) return;
        panelBox.animate().cancel();
        panelBox.setTranslationY(0);
        panelBox.setVisibility(v && panelShown ? View.VISIBLE : View.GONE);
        expBtn.setVisibility(v ? View.VISIBLE : View.GONE);
        if (musBar != null) musBar.setVisibility(v ? View.VISIBLE : View.GONE);
        if (srchBar != null) srchBar.setVisibility(v && !NavTurn.active() ? View.VISIBLE : View.GONE);
    }

    void setPanel(boolean show, boolean user) {
        if (user) handler.removeCallbacks(autoHide);
        if (show == panelShown) return;
        panelShown = show;
        expBtn.setExpanded(!show);
        if (!overlaysUp) {
            panelBox.setVisibility(show ? View.VISIBLE : View.GONE);
            if (freeform()) {
                handler.removeCallbacks(mapLaunch);
                handler.postDelayed(mapLaunch, 300);
            }
            return;
        }
        panelBox.animate().cancel();
        if (show) {
            panelBox.setVisibility(View.VISIBLE);
            panelBox.setTranslationY(panelH);
            panelBox.animate().translationY(0).setDuration(220).start();
        } else {
            panelBox.animate().translationY(panelH).setDuration(220).withEndAction(new Runnable() {
                @Override
                public void run() {
                    if (!panelShown) panelBox.setVisibility(View.GONE);
                    panelBox.setTranslationY(0);
                }
            }).start();
        }
        if (btnAnim != null) btnAnim.cancel();
        final int m0 = musLp != null ? musLp.y : 0, m1 = musY(show);
        btnAnim = android.animation.ValueAnimator.ofInt(btnLp.y, btnY(show));
        btnAnim.setDuration(220);
        btnAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                btnLp.y = (Integer) a.getAnimatedValue();
                if (musBar != null) {
                    musLp.y = Math.round(m0 + (m1 - m0) * a.getAnimatedFraction());
                    try {
                        wm.updateViewLayout(musBar, musLp);
                    } catch (Throwable ignored) {
                        RxLog.w(ignored);
                    }
                }
                try {
                    wm.updateViewLayout(expBtn, btnLp);
                } catch (Throwable ignored) {
                    RxLog.w(ignored);
                }
            }
        });
        btnAnim.start();
    }

    // ---------------------------------------------------------------- "Nereye?" çubuğu (haritanın sol üstünde)
    private View srchBar;

    private View searchPill() {
        TextView t = new TextView(this);
        t.setText("Nereye?");
        t.setTextColor(0xFFE6EBF1);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(22));
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(18), 0, dp(18), 0);
        t.setCompoundDrawablePadding(dp(12));
        Drawable d = OemConsole.icon(this, "ic_search");
        if (d != null) {
            d.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFF8FE9FF, android.graphics.PorterDuff.Mode.SRC_IN));
            d.setBounds(0, 0, dp(24), dp(24));
            t.setCompoundDrawables(d, null, null, null);
        }
        StateListDrawable s = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(0xF0243042);
        dn.setCornerRadius(dp(28));
        dn.setStroke(Math.max(1, dp(1)), 0x40FFFFFF);
        GradientDrawable nm = new GradientDrawable();
        nm.setColor(0xE0161B24);
        nm.setCornerRadius(dp(28));
        nm.setStroke(Math.max(1, dp(1)), 0x40FFFFFF);
        s.addState(new int[]{android.R.attr.state_pressed}, dn);
        s.addState(new int[]{}, nm);
        t.setBackground(s);
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, NereyeActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            }
        });
        return t;
    }

    private void addSearchBar() {
        srchBar = searchPill();
        android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(dp(300), dp(56), android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, android.graphics.PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = RAIL_W() + dp(24);
        lp.y = dp(72);
        lp.setTitle("rx-nereye");
        try {
            wm.addView(srchBar, lp);
        } catch (Throwable t) {
            srchBar = null;
        }
    }

    // ---------------------------------------------------------------- müzik düğmeleri (harita üstünde)
    static final String SPOTIFY = "com.spotify.music";
    private MusicBar musBar;
    private android.view.WindowManager.LayoutParams musLp;

    private int musY(boolean shown) {
        return shown ? panelH + dp(18) : dp(43);
    }

    private void addMusicBar() {
        musBar = new MusicBar(this);
        musLp = new android.view.WindowManager.LayoutParams(dp(176), dp(54), android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, android.graphics.PixelFormat.TRANSLUCENT);
        musLp.gravity = Gravity.BOTTOM | Gravity.LEFT;
        musLp.x = RAIL_W() + dp(146);
        musLp.y = musY(panelShown);
        musLp.setTitle("rx-muzik");
        try {
            wm.addView(musBar, musLp);
        } catch (Throwable t) {
            musBar = null;
        }
    }

    private final Runnable musTick = new Runnable() {
        @Override
        public void run() {
            if (musBar != null) {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                musBar.setPlaying(am != null && am.isMusicActive());
            }
            if (srchBar != null && overlaysUp && expBtn.getVisibility() == View.VISIBLE) {
                // navigasyon sürerken Navit'in dönüş kartı aynı köşede: çubuğu gizle
                int want = NavTurn.active() ? View.GONE : View.VISIBLE;
                if (srchBar.getVisibility() != want) srchBar.setVisibility(want);
            }
            handler.postDelayed(this, 1000);
        }
    };

    /** Çalmaya başlat: önce etkin oynatıcıya PLAY, müzik başlamazsa doğrudan Spotify'a. */
    void musicPlay() {
        mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null && am.isMusicActive()) return;
                if (getPackageManager().getLaunchIntentForPackage(SPOTIFY) == null) return;
                for (int a : new int[]{android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP}) {
                    Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON);
                    i.setPackage(SPOTIFY);
                    i.putExtra(Intent.EXTRA_KEY_EVENT, new android.view.KeyEvent(a, android.view.KeyEvent.KEYCODE_MEDIA_PLAY));
                    sendBroadcast(i);
                }
            }
        }, 2500);
    }

    private final Runnable autoPlay = new Runnable() {
        @Override
        public void run() {
            if (!prefs.getBoolean("autoPlay", true)) return;
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null && am.isMusicActive()) return;
            if (getPackageManager().getLaunchIntentForPackage(SPOTIFY) == null) return;
            musicPlay();
        }
    };

    /** Yarı saydam kapsül: önceki · çal/duraklat · sonraki. Uzun basış: açılışta otomatik çalmayı aç/kapa. */
    final class MusicBar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final android.graphics.Path path = new android.graphics.Path();
        private boolean playing;
        private int down = -1;

        MusicBar(Context c) {
            super(c);
            setContentDescription("Müzik");
            setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    boolean ap = !prefs.getBoolean("autoPlay", true);
                    prefs.edit().putBoolean("autoPlay", ap).apply();
                    Toast.makeText(MainActivity.this, ap ? "Açılışta müzik otomatik çalar" : "Açılışta otomatik çalma kapalı", Toast.LENGTH_SHORT).show();
                    down = -1;
                    invalidate();
                    return true;
                }
            });
        }

        void setPlaying(boolean v) {
            if (v != playing) {
                playing = v;
                invalidate();
            }
        }

        private int zone(float x) {
            return Math.max(0, Math.min(2, (int) (x / (getWidth() / 3f))));
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    down = zone(e.getX());
                    invalidate();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                    if (down >= 0 && zone(e.getX()) == down && e.getEventTime() - e.getDownTime() < 500) {
                        if (down == 0) mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                        else if (down == 2) mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT);
                        else if (playing) {
                            mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE);
                            playing = false;
                        } else {
                            musicPlay();
                            playing = true;
                        }
                    }
                    down = -1;
                    invalidate();
                    break;
                case android.view.MotionEvent.ACTION_CANCEL:
                    down = -1;
                    invalidate();
                    break;
            }
            super.onTouchEvent(e);
            return true;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density, cy = h / 2f;
            r.set(d, d, w - d, h - d);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x960C1016);
            c.drawRoundRect(r, h / 2f, h / 2f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(d);
            p.setColor(0x32FFFFFF);
            c.drawRoundRect(r, h / 2f, h / 2f, p);
            p.setStyle(Paint.Style.FILL);
            float cw = w / 3f;
            if (down >= 0) {
                p.setColor(0x30FFFFFF);
                c.drawCircle(cw * down + cw / 2f, cy, h * 0.42f, p);
            }
            p.setColor(0x28FFFFFF);
            c.drawCircle(w / 2f, cy, 20 * d, p);
            p.setColor(0xFFF2F5F8);
            float s = 9 * d;
            // önceki
            float x = cw / 2f;
            c.drawRect(x - s, cy - s, x - s + 3 * d, cy + s, p);
            tri(c, x + s, cy - s, x + s, cy + s, x - s + 4 * d, cy);
            // sonraki
            x = w - cw / 2f;
            c.drawRect(x + s - 3 * d, cy - s, x + s, cy + s, p);
            tri(c, x - s, cy - s, x - s, cy + s, x + s - 4 * d, cy);
            // çal / duraklat
            x = w / 2f;
            if (playing) {
                c.drawRect(x - 7 * d, cy - s, x - 3 * d, cy + s, p);
                c.drawRect(x + 3 * d, cy - s, x + 7 * d, cy + s, p);
            } else {
                tri(c, x - 5 * d, cy - s, x - 5 * d, cy + s, x + 9 * d, cy);
            }
        }

        private void tri(Canvas c, float ax, float ay, float bx, float by, float cx2, float cy2) {
            path.reset();
            path.moveTo(ax, ay);
            path.lineTo(bx, by);
            path.lineTo(cx2, cy2);
            path.close();
            c.drawPath(path, p);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        // ana ekran görünürken çalışan zamanlayıcılar (arka planda boşuna uyanmasın)
        handler.removeCallbacks(blinkTick);
        handler.post(blinkTick);
        handler.removeCallbacks(musTick);
        handler.post(musTick);
        overlaysVisible(true);
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacks(blinkTick);
        handler.removeCallbacks(musTick);
        overlaysVisible(false);
    }

    /** Haritanın sol altındaki genişlet / daralt düğmesi. */
    static final class ExpandBtn extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private boolean expanded;

        ExpandBtn(Context c) {
            super(c);
            setClickable(true);
            setContentDescription("Haritayı genişlet");
        }

        void setExpanded(boolean e) {
            expanded = e;
            setContentDescription(e ? "Klimayı göster" : "Haritayı genişlet");
            invalidate();
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
            r.set(d, d, w - d, h - d);
            p.setStyle(Paint.Style.FILL);
            p.setColor(isPressed() ? 0xF0303C4E : 0xE01A212B);
            c.drawRoundRect(r, 12 * d, 12 * d, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(d);
            p.setColor(0x40FFFFFF);
            c.drawRoundRect(r, 12 * d, 12 * d, p);
            p.setColor(0xFFF2F5F8);
            p.setStrokeWidth(2.4f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            float x0 = w * 0.27f, y0 = h * 0.27f, s = w * 0.46f;
            if (!expanded) {
                // dışa bakan oklar: haritayı büyüt
                line(c, x0, y0, s, 0.12f, 0.88f, 0.88f, 0.12f);
                line(c, x0, y0, s, 0.88f, 0.12f, 0.52f, 0.12f);
                line(c, x0, y0, s, 0.88f, 0.12f, 0.88f, 0.48f);
                line(c, x0, y0, s, 0.12f, 0.88f, 0.48f, 0.88f);
                line(c, x0, y0, s, 0.12f, 0.88f, 0.12f, 0.52f);
            } else {
                // içe bakan oklar: klimayı geri getir
                line(c, x0, y0, s, 1.0f, 0.0f, 0.6f, 0.4f);
                line(c, x0, y0, s, 0.6f, 0.4f, 0.6f, 0.12f);
                line(c, x0, y0, s, 0.6f, 0.4f, 0.88f, 0.4f);
                line(c, x0, y0, s, 0.0f, 1.0f, 0.4f, 0.6f);
                line(c, x0, y0, s, 0.4f, 0.6f, 0.4f, 0.88f);
                line(c, x0, y0, s, 0.4f, 0.6f, 0.12f, 0.6f);
            }
        }

        private void line(Canvas c, float x0, float y0, float s, float ax, float ay, float bx, float by) {
            c.drawLine(x0 + ax * s, y0 + ay * s, x0 + bx * s, y0 + by * s, p);
        }
    }

    /** Kalkış tablosu satırı: 01  EV  adres  → */
    private View destRow(String no, String name, String addr, final String key, boolean first) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(Console.outlineBg(this, 0x00000000));
        TextView n = Console.label(this, no, 13, Console.DIM, Console.mono());
        r.addView(n, new LinearLayout.LayoutParams(dp(40), LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView nm = Console.label(this, name, 28, Console.TXT, Console.cond());
        r.addView(nm, new LinearLayout.LayoutParams(dp(62), LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView ad = Console.label(this, addr, 13, Console.DIM, Console.mono());
        ad.setEllipsize(android.text.TextUtils.TruncateAt.END);
        r.addView(ad, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView ar = Console.label(this, "→", 30, first ? Console.ORG : Console.TXT, Typeface.create("sans-serif-light", Typeface.NORMAL));
        r.addView(ar);
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goTo(key);
            }
        });
        r.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                savePlaceFromClipboard(key);
                return true;
            }
        });
        return r;
    }

    /** BUĞU / BUZ tuşu: üst solda LED, kalın başlık, altta eşit aralıklı açıklama. */
    final class ModeKey extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String title, sub;
        private String status;
        private boolean lit;

        ModeKey(String title, String sub) {
            super(MainActivity.this);
            this.title = title;
            this.sub = sub;
            setClickable(true);
            setBackground(Console.keyBg(MainActivity.this));
        }

        void setLit(boolean v) {
            lit = v;
            invalidate();
        }

        void setStatus(String s) {
            status = s;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            p.setColor(lit ? Console.ORG : Console.OFF);
            c.drawCircle(dp(16), dp(20), dp(4), p);
            p.setColor(Console.TXT);
            p.setTypeface(Console.condBold());
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 18, getResources().getDisplayMetrics()));
            c.drawText(title, dp(30), dp(27), p);
            p.setColor(status != null ? Console.ORG : Console.DIM);
            p.setTypeface(Console.mono());
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11, getResources().getDisplayMetrics()));
            c.drawText(status != null ? status : sub, dp(16), getHeight() - dp(14), p);
        }
    }

    /** Harita yuvası: pencere gelene kadar sade bir yer tutucu. */
    final class MapSlot extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        MapSlot(Context c) {
            super(c);
            setClickable(true);
        }

        @Override
        protected void onDraw(Canvas c) {
            p.setColor(isPressed() ? 0xFF1C222C : 0xFF141820);
            c.drawRoundRect(new android.graphics.RectF(0, 0, getWidth(), getHeight()), dp(14), dp(14), p);
            p.setColor(Console.DIM);
            p.setTypeface(Console.mono());
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13, getResources().getDisplayMetrics()));
            c.drawText("HARİTA · " + prefs.getString("navName", "ORGANIC MAPS").toUpperCase(TR), getWidth() / 2f, getHeight() / 2f, p);
            c.drawText("dokun: aç", getWidth() / 2f, getHeight() / 2f + dp(22), p);
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }
    }

    /** Harita çerçevesi: dört köşede turuncu vizör işaretleri. */
    final class MapFrame extends FrameLayout {
        private final Paint p = new Paint();

        MapFrame(Context c) {
            super(c);
            setWillNotDraw(false);
            int m = dp(10);
            setPadding(m, m, m, m);
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            p.setColor(Console.ORG);
            p.setStrokeWidth(dp(2));
            float w = getWidth(), h = getHeight(), L = dp(18), o = dp(1);
            c.drawLine(o, o, L, o, p);
            c.drawLine(o, o, o, L, p);
            c.drawLine(w - o, o, w - L, o, p);
            c.drawLine(w - o, o, w - o, L, p);
            c.drawLine(o, h - o, L, h - o, p);
            c.drawLine(o, h - o, o, h - L, p);
            c.drawLine(w - o, h - o, w - L, h - o, p);
            c.drawLine(w - o, h - o, w - o, h - L, p);
        }
    }

    /** Bluetooth müzik paneli (büyük). */
    private View musicPanel() {
        LinearLayout m = new LinearLayout(this);
        m.setOrientation(LinearLayout.VERTICAL);
        TextView head = Console.label(this, "BLUETOOTH · MÜZİK  ›", 12, Console.DIM, Console.mono());
        head.setPadding(0, dp(6), 0, dp(6));
        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(2);
            }
        });
        m.addView(head);
        musicTitle = Console.label(this, "", 38, Console.TXT, Console.cond());
        musicTitle.setVisibility(View.GONE);   // şarkı adı gelince görünür
        musicTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(10);
        m.addView(musicTitle, tp);
        musicArtist = Console.label(this, "", 13, Console.DIM, Console.mono());
        musicArtist.setVisibility(View.GONE);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(6);
        m.addView(musicArtist, ap);
        View.OnClickListener openMusic = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(2);
            }
        };
        musicTitle.setOnClickListener(openMusic);
        musicArtist.setOnClickListener(openMusic);
        m.addView(new View(this), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        View line = Console.rule(this, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.bottomMargin = dp(10);
        m.addView(line, lp);
        LinearLayout ctl = new LinearLayout(this);
        String[] s = {"◀◀", "▶  ‖", "▶▶"};
        final int[] codes = {android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, android.view.KeyEvent.KEYCODE_MEDIA_NEXT};
        for (int i = 0; i < 3; i++) {
            final int code = codes[i];
            TextView b = Console.label(this, s[i], 20, Console.TXT, Console.mono());
            b.setGravity(Gravity.CENTER);
            b.setBackground(Console.outlineBg(this, i == 1 ? Console.ORG : Console.RULE));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mediaKey(code);
                }
            });
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, i == 1 ? 1.4f : 1f);
            if (i > 0) bp.leftMargin = dp(8);
            ctl.addView(b, bp);
        }
        m.addView(ctl, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(64)));
        return m;
    }

    private void mediaKey(int code) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code));
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code));
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
    }

    private TextView modeButton(String icon, String title, String sub) {
        TextView t = new TextView(this);
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        sb.append(title);
        sb.setSpan(new android.text.style.AbsoluteSizeSpan(20, true), 0, title.length(), 0);
        sb.setSpan(new android.text.style.ForegroundColorSpan(TEXT), 0, title.length(), 0);
        int st = sb.length();
        sb.append("\n").append(sub);
        sb.setSpan(new android.text.style.AbsoluteSizeSpan(14, true), st, sb.length(), 0);
        sb.setSpan(new android.text.style.ForegroundColorSpan(MUTED), st, sb.length(), 0);
        t.setText(sb);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(dp(16), 0, dp(12), 0);
        StateListDrawable s = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(0xFF1E3A5C);
        dn.setCornerRadius(dp(16));
        GradientDrawable nm = new GradientDrawable();
        nm.setColor(0xFF13263B);
        nm.setCornerRadius(dp(16));
        s.addState(new int[]{android.R.attr.state_pressed}, dn);
        s.addState(new int[]{}, nm);
        t.setBackground(s);
        Drawable d = getResources().getDrawable(getResources().getIdentifier(icon, "drawable", getPackageName()), null).mutate();
        d.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFF4DA3FF, android.graphics.PorterDuff.Mode.SRC_IN));
        d.setBounds(0, 0, dp(34), dp(34));
        t.setCompoundDrawables(d, null, null, null);
        t.setCompoundDrawablePadding(dp(12));
        return t;
    }

    private void openNav() {
        String p = prefs.getString("navPkg", null);
        String[] cands = p != null ? new String[]{p} : new String[]{"app.organicmaps", "app.organicmaps.web", "com.mapswithme.maps.pro"};
        for (String k : cands) {
            Intent li = getPackageManager().getLaunchIntentForPackage(k);
            if (li != null) {
                li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(li);
                    return;
                } catch (Exception ignored) {
                    RxLog.w(ignored);
                }
            }
        }
        Toast.makeText(this, "Organic Maps bulunamadı. Değiştirmek için basılı tutun.", Toast.LENGTH_LONG).show();
    }

    private void assignNav() {
        final List<ResolveInfo> apps = Apps.load(this);
        final CharSequence[] names = new CharSequence[apps.size()];
        for (int k = 0; k < apps.size(); k++) names[k] = apps.get(k).loadLabel(getPackageManager());
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Navigasyon kartına uygulama seç")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        prefs.edit().putString("navPkg", apps.get(w).activityInfo.packageName).putString("navName", names[w].toString()).apply();
                        recreate();
                    }
                })
                .setNegativeButton("Organic Maps'e dön", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        prefs.edit().remove("navPkg").remove("navName").apply();
                        recreate();
                    }
                })
                .show();
    }

    private void setLabel(TextView t, String s) {
        if (t.getCompoundDrawables()[1] == null) t.setText(s.toUpperCase(TR));
    }

    private GradientDrawable rounded(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(20));
        g.setStroke(Math.max(1, dp(1f)), stroke);
        return g;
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
            startActivity(li);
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
        cs.setSpan(new android.text.style.ForegroundColorSpan(Console.ORG), 2, 3, 0);
        clock.setText(cs);
        date.setText(new SimpleDateFormat("HH:mm  ·  EEEE dd.MM", TR).format(now).toUpperCase(TR));
    }

    @Override
    protected void onResume() {
        super.onResume();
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
        if (freeform() && System.currentTimeMillis() - lastMapLaunch > 4000) {
            handler.removeCallbacks(mapLaunch);
            handler.postDelayed(mapLaunch, 700);
        }
    }

    private final Runnable mapLaunch = new Runnable() {
        @Override
        public void run() {
            embedMap(false);
        }
    };

    private boolean freeform() {
        try {
            return android.provider.Settings.Global.getInt(getContentResolver(), "enable_freeform_support", 0) == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Haritayı navigasyon kartının tam yerinde serbest pencere olarak açar. */
    private void embedMap(boolean userTap) {
        if (navCard == null || navCard.getWidth() == 0) return;
        Intent li = null;
        String p = prefs.getString("navPkg", null);
        String[] cands = p != null ? new String[]{p} : new String[]{NAVIT, "app.organicmaps.web", "app.organicmaps", "com.mapswithme.maps.pro"};
        for (String k : cands) {
            li = getPackageManager().getLaunchIntentForPackage(k);
            if (li != null) break;
        }
        if (li == null) {
            if (userTap) openNav();
            return;
        }
        int[] xy = new int[2];
        navCard.getLocationOnScreen(xy);
        android.graphics.Rect r = new android.graphics.Rect(xy[0], xy[1], xy[0] + navCard.getWidth(), xy[1] + navCard.getHeight());
        android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
        o.setLaunchBounds(r);
        try {
            android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 5);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        lastMapLaunch = System.currentTimeMillis();
        try {
            startActivity(li, o.toBundle());
        } catch (Throwable t) {
            if (userTap) openNav();
        }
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

    /** 11-15 V aralığını gösteren ince bar. 12.4 V altı ve 15 V üstü kırmızı. */
    static class VoltBar extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float v = 12.6f;

        VoltBar(Context c) {
            super(c);
            track.setColor(0xFF2A261C);
        }

        void set(float volts) {
            v = volts;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), rad = h / 2f;
            r.set(0, 0, w, h);
            canvas.drawRoundRect(r, rad, rad, track);
            float f = Math.max(0f, Math.min(1f, (v - 11f) / 4f));
            fill.setColor((v < 12.4f || v > 15f) ? 0xFFD0664E : GOLD);
            r.set(0, 0, Math.max(h, w * f), h);
            canvas.drawRoundRect(r, rad, rad, fill);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (overlaysUp) {
            try {
                wm.removeView(panelBox);
                wm.removeView(expBtn);
                if (musBar != null) wm.removeView(musBar);
                if (srchBar != null) wm.removeView(srchBar);
            } catch (Throwable ignored) {
                RxLog.w(ignored);
            }
            overlaysUp = false;
        }
        if (climate != null) climate.stop();
        Drive.get(this).remove(driveL);
        try {
            getApplicationContext().unregisterReceiver(wheelKey);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        if (recog != null) recog.destroy();
        OfflineVoice.get(this).stop();
        if (tts != null) tts.shutdown();
        if (tone != null) tone.release();
    }


    // ---------------------------------------------------------------- sesli komut
    private android.speech.SpeechRecognizer recog;
    private android.speech.tts.TextToSpeech tts;
    private boolean ttsOk;

    private void say(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
        if (tts == null) {
            final String first = text;
            tts = new android.speech.tts.TextToSpeech(getApplicationContext(), new android.speech.tts.TextToSpeech.OnInitListener() {
                @Override
                public void onInit(int status) {
                    ttsOk = status == android.speech.tts.TextToSpeech.SUCCESS;
                    if (ttsOk) {
                        tts.setLanguage(new java.util.Locale("tr", "TR"));
                        tts.speak(first, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "rx");
                    }
                }
            });
            return;
        }
        if (ttsOk) tts.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "rx");
    }

    /** Direksiyondaki sesli komut tuşu: ünite 89 kodlu tuş yayını gönderiyor. */
    static final int WHEEL_VOICE_KEY = 89;
    private long lastWheel;
    private final android.content.BroadcastReceiver wheelKey = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context c, Intent i) {
            Bundle b = i.getExtras();
            if (b == null) return;
            boolean hit = false;
            StringBuilder dbg = new StringBuilder();
            for (String k : b.keySet()) {
                Object v = b.get(k);
                dbg.append(k).append('=').append(v).append(' ');
                if (v instanceof Integer && (Integer) v == WHEEL_VOICE_KEY) hit = true;
                if (v instanceof Byte && ((Byte) v & 0xFF) == WHEEL_VOICE_KEY) hit = true;
            }
            android.util.Log.i("RXSES", "tuş: " + dbg);
            long now = System.currentTimeMillis();
            if (hit && now - lastWheel > 1200) {
                lastWheel = now;
                listen();
            }
        }
    };

    private final Runnable voskRelease = new Runnable() {
        @Override
        public void run() {
            OfflineVoice.get(MainActivity.this).release();
        }
    };

    void listen() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 78);
            return;
        }
        final OfflineVoice ov = OfflineVoice.get(this);
        if (ov.available()) {
            if (tts != null && ttsOk) tts.stop();
            ov.listen(new OfflineVoice.Callback() {
                @Override
                public void onStatus(String m) {
                    Toast.makeText(MainActivity.this, m, Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onText(String t) {
                    android.util.Log.i("RXSES", "vosk: " + t);
                    handler.removeCallbacks(voskRelease);
                    handler.postDelayed(voskRelease, 60000);
                    handleTexts(java.util.Collections.singletonList(t));
                }

                @Override
                public void onFail(String why) {
                    say(why);
                }
            });
            return;
        }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Ses tanıma servisi yok", Toast.LENGTH_LONG).show();
            return;
        }
        if (tts != null && ttsOk) tts.stop();
        if (recog == null) {
            recog = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
            recog.setRecognitionListener(new android.speech.RecognitionListener() {
                public void onReadyForSpeech(Bundle b) {
                    Toast.makeText(MainActivity.this, "Dinliyorum…", Toast.LENGTH_SHORT).show();
                }

                public void onBeginningOfSpeech() {
                }

                public void onRmsChanged(float v) {
                }

                public void onBufferReceived(byte[] b) {
                }

                public void onEndOfSpeech() {
                }

                public void onError(int e) {
                    String m = e == android.speech.SpeechRecognizer.ERROR_NO_MATCH || e == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "Anlayamadım"
                            : e == android.speech.SpeechRecognizer.ERROR_NETWORK || e == android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "İnternet yok"
                            : "Ses tanıma hatası " + e;
                    say(m);
                    android.util.Log.w("RXSES", "hata " + e);
                }

                public void onResults(Bundle b) {
                    java.util.ArrayList<String> r = b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    android.util.Log.i("RXSES", "sonuç " + r);
                    handleTexts(r);
                }

                public void onPartialResults(Bundle b) {
                }

                public void onEvent(int t, Bundle b) {
                }
            });
        }
        Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR");
        i.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        try {
            recog.startListening(i);
        } catch (Throwable t) {
            Toast.makeText(this, "Dinleme başlamadı: " + t, Toast.LENGTH_LONG).show();
        }
    }

    /** ZLink'i (CarPlay) tam ekran açar; Bluetooth kapalıysa açar, telefon ZLink ile otomatik bağlanır. */
    void startCarPlay() {
        if (SpeedActivity.current != null) SpeedActivity.current.finish();
        try {
            android.bluetooth.BluetoothAdapter bt = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            if (bt != null && !bt.isEnabled()) bt.enable();
        } catch (Throwable t) {
            android.util.Log.w("RXSES", "bluetooth", t);
        }
        Intent z = getPackageManager().getLaunchIntentForPackage("com.zjinnova.zlink");
        if (z == null) {
            say("ZLink yüklü değil");
            return;
        }
        say("Telefona bağlanıyor");
        z.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
            try {
                android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 1); // tam ekran
            } catch (Throwable ignored) {
                RxLog.w(ignored);
            }
            startActivity(z, o.toBundle());
        } catch (Throwable t) {
            startActivity(z);
        }
    }

    private void handleTexts(java.util.List<String> r) {
        if (r != null) for (String t : r) {
            VoiceCmd c = VoiceCmd.parse(t);
            if (c != null) {
                run(c);
                return;
            }
        }
        say(r == null || r.isEmpty() || r.get(0).isEmpty() ? "Anlayamadım" : "Anlamadım: " + r.get(0));
    }

    private static String deg(float v) {
        return (v == Math.floor(v) ? String.valueOf((int) v) : String.valueOf((int) v) + " buçuk") + " derece";
    }

    private void run(VoiceCmd c) {
        Climate.State st = climate == null ? null : climate.last;
        boolean pw = st != null && st.valid && st.power;
        float curL = st != null && st.tempL > 0 && st.tempL < 0xFE ? st.tempL / 2f : 22;
        float curR = st != null && st.tempR > 0 && st.tempR < 0xFE ? st.tempR / 2f : curL;
        switch (c.kind) {
            case GO_HOME:
                say("Eve rota");
                goTo("ev");
                return;
            case GO_WORK:
                say("İşe rota");
                goTo("is");
                return;
            case CARPLAY:
                startCarPlay();
                return;
            case MUSIC_PLAY:
                musicPlay();
                return;
            case MUSIC_PAUSE:
                mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE);
                return;
            case MUSIC_NEXT:
                mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT);
                return;
            case MUSIC_PREV:
                mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                return;
            case RADAR_ON:
                Drive.get(this).setRadar(true);
                say("Radar uyarısı açık");
                return;
            case RADAR_OFF:
                Drive.get(this).setRadar(false);
                say("Radar uyarısı kapalı");
                return;
            case RADAR_NEAR: {
                Drive d = Drive.get(this);
                RoadIndex ri = d.roads();
                if (ri == null || d.loc == null) {
                    say(ri == null ? "Yol dosyası yüklü değil" : "Konum yok");
                    return;
                }
                double[] cam = ri.nearestCam(d.loc.getLatitude(), d.loc.getLongitude(), d.heading);
                if (cam == null || cam[0] > 50000) {
                    say("Yakında kayıtlı radar yok");
                    return;
                }
                String dist = cam[0] < 1000 ? ((int) (Math.round(cam[0] / 50.0) * 50)) + " metre"
                        : String.format(new java.util.Locale("tr", "TR"), "%.1f", cam[0] / 1000).replace(",0", "") + " kilometre";
                String where = d.heading < 0 ? "" : (cam[2] > 0 ? " ileride" : " uzakta, gidiş yönünde değil");
                String lim = cam[1] > 0 && cam[1] < 255 ? ", sınır " + (int) cam[1] : "";
                say("En yakın radar " + dist + where + lim + (d.radarOn() ? "" : ". Radar uyarısı kapalı"));
                return;
            }
            case SPEED_PAGE:
                say("Sürüş modu");
                if (SpeedActivity.current == null) openSpeed();
                return;
            case MAP_PAGE:
                if (SpeedActivity.current != null) SpeedActivity.current.finish();
                return;
            case DEFOG:
                say("Buğu giderici");
                runMode(ClimateMacro.DEFOG, oem.defogView());
                return;
            case DEFROST:
                say("Buz çözücü");
                runMode(ClimateMacro.DEFROST, oem.defrostView());
                return;
            case CLIMATE_OFF:
                say("Klima kapanıyor");
                macro.run(ClimateMacro.ALL_OFF, new ClimateMacro.Progress() {
                    @Override
                    public void onStatus(String text, boolean done) {
                    }
                });
                return;
            case CLIMATE_ON:
            case AUTO:
                if (pw && st.auto) {
                    say("Klima zaten açık");
                    return;
                }
                say("Klima otomatik");
                climate.send(Climate.AUTO, 0);
                return;
        }
        if (climate == null) {
            say("Klimaya bağlanılamadı");
            return;
        }
        if (!pw) {
            // önce klimayı aç, sonra komutu uygula
            climate.send(Climate.AUTO, 0);
            final VoiceCmd again = c;
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    Climate.State s2 = climate.last;
                    if (s2 != null && s2.valid && s2.power) MainActivity.this.run(again);
                    else say("Klima açılamadı");
                }
            }, 1500);
            return;
        }
        switch (c.kind) {
            case TEMP_SET: {
                float t = Math.max(16, Math.min(32, c.value));
                oem.tempTo(true, t);
                oem.tempTo(false, t);
                say(deg(t));
                break;
            }
            case TEMP_UP: {
                float t = Math.min(32, curL + 2);
                oem.tempTo(true, t);
                oem.tempTo(false, Math.min(32, curR + 2));
                say("Isıtıyorum, " + deg(t));
                break;
            }
            case TEMP_DOWN: {
                float t = Math.max(16, curL - 2);
                oem.tempTo(true, t);
                oem.tempTo(false, Math.max(16, curR - 2));
                say("Serinletiyorum, " + deg(t));
                break;
            }
            case FAN_SET:
                oem.fanTo((int) c.value);
                say("Fan " + (int) c.value);
                break;
            case FAN_UP:
                oem.fanTo(Math.min(5, st.fan + 1));
                say("Fan " + Math.min(5, st.fan + 1));
                break;
            case FAN_DOWN:
                oem.fanTo(Math.max(1, st.fan - 1));
                say("Fan " + Math.max(1, st.fan - 1));
                break;
            case RECIRC_ON:
                if (!st.recirc) climate.send(Climate.RECIRC, 0);
                say("İç hava");
                break;
            case RECIRC_OFF:
                if (st.recirc) climate.send(Climate.RECIRC, 0);
                say("Dış hava");
                break;
            case AC_ON:
                if (!st.ac) climate.send(Climate.AC, 0);
                say("A C açık");
                break;
            case AC_OFF:
                if (st.ac) climate.send(Climate.AC, 0);
                say("A C kapalı");
                break;
            default:
                break;
        }
    }

    // ---------------------------------------------------------------- hız sayfası
    void openSpeed() {
        startActivity(new Intent(this, SpeedActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private float swX, swY;
    private boolean swOk;

    /** Klima panelinin dışında sağdan sola kaydırınca hız sayfası açılır. */
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                swX = e.getRawX();
                swY = e.getRawY();
                int[] xy = new int[2];
                oem.getLocationOnScreen(xy);
                swOk = overlaysUp || !panelShown || swY < xy[1];
                break;
            case android.view.MotionEvent.ACTION_UP:
                float dx = e.getRawX() - swX, dy = e.getRawY() - swY;
                if (swOk && dx < -dp(140) && Math.abs(dy) < Math.abs(dx) * 0.6f) {
                    swOk = false;
                    openSpeed();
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
        if (code == 78 && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) listen();
    }
}
