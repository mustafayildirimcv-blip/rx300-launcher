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

/** MainActivity'den ayrıldı (davranış aynı). */
final class HomeOverlays {
    final MainActivity a;

    HomeOverlays(MainActivity a) {
        this.a = a;
    }

    // ---------------------------------------------------------------- klima paneli aç / kapa
    LinearLayout panelBox;
    FrameLayout navHolder;
    ExpandBtn expBtn;
    boolean panelShown = true, overlayMode, overlaysUp;
    int panelH;
    android.view.WindowManager wm;
    private android.view.WindowManager.LayoutParams panelLp, btnLp;
    private android.animation.ValueAnimator btnAnim;

    final Runnable autoHide = new Runnable() {
        @Override
        public void run() {
            setPanel(false, false);
        }
    };

    boolean canOverlay() {
        try {
            return android.provider.Settings.canDrawOverlays(a);
        } catch (Throwable t) {
            return false;
        }
    }

    private int btnY(boolean shown) {
        // kapalıyken Navit'in sol alttaki hız kartının hemen üstünde durur
        return shown ? panelH + a.dp(Dims.FLOAT_GAP) : a.dp(Dims.EXPAND_Y_HIDDEN);
    }

    void addOverlays() {
        try {
            wm = (android.view.WindowManager) a.getSystemService(a.WINDOW_SERVICE);
            int type = android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
            int fl = android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            panelLp = new android.view.WindowManager.LayoutParams(android.view.WindowManager.LayoutParams.MATCH_PARENT, panelH, type, fl, android.graphics.PixelFormat.TRANSLUCENT);
            panelLp.gravity = Gravity.BOTTOM | Gravity.LEFT;
            panelLp.setTitle("rx-klima");
            wm.addView(panelBox, panelLp);
            btnLp = new android.view.WindowManager.LayoutParams(a.dp(Dims.EXPAND_BTN), a.dp(Dims.EXPAND_BTN), type, fl, android.graphics.PixelFormat.TRANSLUCENT);
            btnLp.gravity = Gravity.BOTTOM | Gravity.LEFT;
            btnLp.x = a.RAIL_W() + a.dp(Dims.EXPAND_X);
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
    void overlaysVisible(boolean v) {
        if (!overlaysUp) return;
        panelBox.animate().cancel();
        panelBox.setTranslationY(0);
        panelBox.setVisibility(v && panelShown ? View.VISIBLE : View.GONE);
        expBtn.setVisibility(v ? View.VISIBLE : View.GONE);
        if (musBar != null) musBar.setVisibility(v ? View.VISIBLE : View.GONE);
        if (srchBar != null) srchBar.setVisibility(v && !NavTurn.active() ? View.VISIBLE : View.GONE);
    }

    void setPanel(boolean show, boolean user) {
        if (user) a.handler.removeCallbacks(autoHide);
        if (show == panelShown) return;
        panelShown = show;
        expBtn.setExpanded(!show);
        a.nav.navitPad();
        if (!overlaysUp) {
            panelBox.setVisibility(show ? View.VISIBLE : View.GONE);
            if (a.nav.freeform()) {
                a.handler.removeCallbacks(a.nav.mapLaunch);
                a.handler.postDelayed(a.nav.mapLaunch, 300);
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
            public void onAnimationUpdate(android.animation.ValueAnimator va) {
                btnLp.y = (Integer) va.getAnimatedValue();
                if (musBar != null) {
                    musLp.y = Math.round(m0 + (m1 - m0) * va.getAnimatedFraction());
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
    View srchBar;

    View searchPill() {
        TextView t = new TextView(a);
        t.setText("Nereye?");
        t.setTextColor(0xFFE6EBF1);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, a.dp(22));
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(a.dp(18), 0, a.dp(18), 0);
        t.setCompoundDrawablePadding(a.dp(12));
        Drawable d = OemConsole.icon(a, "ic_search");
        if (d != null) {
            d.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFF8FE9FF, android.graphics.PorterDuff.Mode.SRC_IN));
            d.setBounds(0, 0, a.dp(24), a.dp(24));
            t.setCompoundDrawables(d, null, null, null);
        }
        StateListDrawable s = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(0xF0243042);
        dn.setCornerRadius(a.dp(28));
        dn.setStroke(Math.max(1, a.dp(1)), 0x40FFFFFF);
        GradientDrawable nm = new GradientDrawable();
        nm.setColor(0xE0161B24);
        nm.setCornerRadius(a.dp(28));
        nm.setStroke(Math.max(1, a.dp(1)), 0x40FFFFFF);
        s.addState(new int[]{android.R.attr.state_pressed}, dn);
        s.addState(new int[]{}, nm);
        t.setBackground(s);
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                a.startActivity(new Intent(a, NereyeActivity.class));
                a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            }
        });
        return t;
    }

    private void addSearchBar() {
        srchBar = searchPill();
        android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(a.dp(Dims.SEARCH_W), a.dp(Dims.SEARCH_H), android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, android.graphics.PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = a.RAIL_W() + a.dp(Dims.SEARCH_X);
        lp.y = a.dp(Dims.SEARCH_Y);
        lp.setTitle("rx-nereye");
        try {
            wm.addView(srchBar, lp);
        } catch (Throwable t) {
            srchBar = null;
        }
    }

    // ---------------------------------------------------------------- müzik düğmeleri (harita üstünde)
    static final String SPOTIFY = "com.spotify.music";
    MusicBar musBar;
    private android.view.WindowManager.LayoutParams musLp;

    private int musY(boolean shown) {
        return shown ? panelH + a.dp(Dims.FLOAT_GAP) : a.dp(Dims.MUSIC_Y_HIDDEN);
    }

    private void addMusicBar() {
        musBar = new MusicBar(a);
        musLp = new android.view.WindowManager.LayoutParams(a.dp(Dims.MUSIC_W), a.dp(Dims.MUSIC_H), android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, android.graphics.PixelFormat.TRANSLUCENT);
        musLp.gravity = Gravity.BOTTOM | Gravity.LEFT;
        musLp.x = a.RAIL_W() + a.dp(Dims.MUSIC_X);
        musLp.y = musY(panelShown);
        musLp.setTitle("rx-muzik");
        try {
            wm.addView(musBar, musLp);
        } catch (Throwable t) {
            musBar = null;
        }
    }

    final Runnable musTick = new Runnable() {
        @Override
        public void run() {
            if (musBar != null) {
                android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(a.AUDIO_SERVICE);
                musBar.setPlaying(am != null && am.isMusicActive());
            }
            if (srchBar != null && overlaysUp && expBtn.getVisibility() == View.VISIBLE) {
                // navigasyon sürerken Navit'in dönüş kartı aynı köşede: çubuğu gizle
                int want = NavTurn.active() ? View.GONE : View.VISIBLE;
                if (srchBar.getVisibility() != want) srchBar.setVisibility(want);
            }
            a.handler.postDelayed(this, 1000);
        }
    };

    /** Çalmaya başlat: önce etkin oynatıcıya PLAY, müzik başlamazsa doğrudan Spotify'a. */
    void musicPlay() {
        a.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY);
        a.handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(a.AUDIO_SERVICE);
                if (am != null && am.isMusicActive()) return;
                if (a.getPackageManager().getLaunchIntentForPackage(SPOTIFY) == null) return;
                for (int act : new int[]{android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP}) {
                    Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON);
                    i.setPackage(SPOTIFY);
                    i.putExtra(Intent.EXTRA_KEY_EVENT, new android.view.KeyEvent(act, android.view.KeyEvent.KEYCODE_MEDIA_PLAY));
                    a.sendBroadcast(i);
                }
            }
        }, 2500);
    }

    final Runnable autoPlay = new Runnable() {
        @Override
        public void run() {
            if (!a.prefs.getBoolean("autoPlay", true)) return;
            android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(a.AUDIO_SERVICE);
            if (am != null && am.isMusicActive()) return;
            if (a.getPackageManager().getLaunchIntentForPackage(SPOTIFY) == null) return;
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
                    boolean ap = !a.prefs.getBoolean("autoPlay", true);
                    a.prefs.edit().putBoolean("autoPlay", ap).apply();
                    Toast.makeText(a, ap ? "Açılışta müzik otomatik çalar" : "Açılışta otomatik çalma kapalı", Toast.LENGTH_SHORT).show();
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
                        if (down == 0) a.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                        else if (down == 2) a.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT);
                        else if (playing) {
                            a.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE);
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

}
