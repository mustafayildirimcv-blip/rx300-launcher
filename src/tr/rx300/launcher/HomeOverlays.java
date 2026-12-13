package tr.rx300.launcher;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.widget.FrameLayout;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** MainActivity'den ayrıldı (davranış aynı). */
final class HomeOverlays {
    final MainActivity a;

    HomeOverlays(MainActivity a) {
        this.a = a;
    }

    // ---------------------------------------------------------------- klima paneli aç / kapa
    LinearLayout panelBox;
    FrameLayout navHolder;
    int panelH;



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
        Drawable d = Ui.icon(a, "ic_search");
        if (d != null) {
            d.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFF8FE9FF, android.graphics.PorterDuff.Mode.SRC_IN));
            d.setBounds(0, 0, a.dp(24), a.dp(24));
            t.setCompoundDrawables(d, null, null, null);
        }
        StateListDrawable s = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(Theme.GLASS_PRESSED);
        dn.setCornerRadius(a.dp(28));
        dn.setStroke(Math.max(1, a.dp(1)), 0x40FFFFFF);
        GradientDrawable nm = new GradientDrawable();
        nm.setColor(Theme.GLASS);
        nm.setCornerRadius(a.dp(28));
        nm.setStroke(Math.max(1, a.dp(1)), Theme.STROKE);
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

    void styleSearchPill(boolean extreme) {
        if (srchBar == null) return;
        StateListDrawable s = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(extreme ? 0xAA08202E : Theme.GLASS_PRESSED);
        dn.setCornerRadius(a.dp(28));
        dn.setStroke(Math.max(1, a.dp(extreme ? 2 : 1)), extreme ? 0xFF22D3EE : 0x40FFFFFF);
        GradientDrawable nm = new GradientDrawable();
        nm.setColor(extreme ? 0x6605070B : Theme.GLASS);
        nm.setCornerRadius(a.dp(28));
        nm.setStroke(Math.max(1, a.dp(extreme ? 1.5f : 1)), extreme ? 0xAA22D3EE : Theme.STROKE);
        s.addState(new int[]{android.R.attr.state_pressed}, dn);
        s.addState(new int[]{}, nm);
        srchBar.setBackground(s);
        if (srchBar instanceof TextView) {
            ((TextView) srchBar).setTextColor(extreme ? 0xFF67E8F9 : 0xFFE6EBF1);
        }
    }

    // ---------------------------------------------------------------- müzik düğmeleri (harita üstünde)
    static final String SPOTIFY = "com.spotify.music";




    /** Çalmaya başlat: önce etkin oynatıcıya PLAY, müzik başlamazsa doğrudan Spotify'a. */
    void musicPlay() {
        if (a.music != null && a.music.bluetoothKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY)) return;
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
            // ünitenin Bluetooth modülü varsa: telefon bağlanınca son şarkıdan devam
            if (a.music != null && a.music.btAvailable()) {
                a.music.autoResume();
                return;
            }
            android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(a.AUDIO_SERVICE);
            if (am != null && am.isMusicActive()) return;
            if (a.getPackageManager().getLaunchIntentForPackage(SPOTIFY) == null) return;
            musicPlay();
        }
    };


}
