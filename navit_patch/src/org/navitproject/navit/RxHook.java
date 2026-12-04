package org.navitproject.navit;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

/**
 * RX300 eki: navit.xml'deki "RXNAV|..." OSD satırı ekrana çizilmez,
 * onun yerine RX300 launcher'a yayın olarak gönderilir.
 */
public final class RxHook {
    private static String last;
    private static long lastAt;
    private static Context ctx;

    /** Android 14+ için: dinleyicileri RECEIVER_EXPORTED bayrağıyla kaydet (Navit'in eksiği). */
    public static Intent reg(Context c, android.content.BroadcastReceiver r, android.content.IntentFilter f) {
        if (android.os.Build.VERSION.SDK_INT >= 26) return c.registerReceiver(r, f, 2);
        return c.registerReceiver(r, f);
    }

    public static boolean hook(String t) {
        if (t == null || !t.startsWith("RXNAV|")) return false;
        try {
            long now = SystemClock.elapsedRealtime();
            if (t.equals(last) && now - lastAt < 1500) return true;
            last = t;
            lastAt = now;
            if (ctx == null) {
                ctx = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            }
            if (ctx != null) {
                Intent i = new Intent("tr.rx300.NAVIT_TURN");
                i.setPackage("tr.rx300.launcher");
                i.putExtra("d", t);
                ctx.sendBroadcast(i);
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    /** Ünite: serbest pencerenin gri başlık çubuğunu (▭ ✕) gizle; harita tüm kutuyu kullansın. */
    public static void noCaption(android.app.Activity a) {
        try {
            final android.view.View d = a.getWindow().getDecorView();
            hideCaption(d);
            d.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
                @Override
                public void onGlobalLayout() {
                    hideCaption(d);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    static void hideCaption(android.view.View d) {
        if (!(d instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup g = (android.view.ViewGroup) d;
        for (int i = 0; i < g.getChildCount(); i++) {
            android.view.View c = g.getChildAt(i);
            if (c instanceof android.view.ViewGroup && c.getClass().getName().contains("Caption")) {
                android.view.ViewGroup cv = (android.view.ViewGroup) c;
                if (cv.getChildCount() > 1) {
                    android.view.View cap = cv.getChildAt(0);
                    if (cap.getVisibility() != android.view.View.GONE) {
                        cap.setVisibility(android.view.View.GONE);
                        cv.requestLayout();
                    }
                }
            }
        }
    }
}
