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
    boolean panelShown = true, overlayMode, overlaysUp;
    int panelH;
    android.view.WindowManager wm;
    private android.view.WindowManager.LayoutParams panelLp;


    boolean canOverlay() {
        try {
            return android.provider.Settings.canDrawOverlays(a);
        } catch (Throwable t) {
            return false;
        }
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
            // klima paneli hep açık: genişlet düğmesi ve müzik kapsülü yok
            overlaysUp = true;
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
        if (srchBar != null) srchBar.setVisibility(v && !navigating ? View.VISIBLE : View.GONE);
    }

    /** Navigasyonda "Nereye?" çubuğu gizlenir: yerine dönüş kartı çıkar. */
    boolean navigating;

    void setNavigating(boolean on) {
        navigating = on;
        if (srchBar != null) srchBar.setVisibility(on ? View.GONE : View.VISIBLE);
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


}
