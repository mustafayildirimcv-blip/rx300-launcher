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

    private static int capId = -1;

    /** Android 10 DecorCaptionView: içerik 0. sırada, başlık çubuğu "android:id/caption". Sadece başlığı gizle. */
    static void hideCaption(android.view.View d) {
        if (capId == -1) capId = d.getResources().getIdentifier("caption", "id", "android");
        if (capId <= 0) return;
        android.view.View cap = d.findViewById(capId);
        if (cap != null && cap.getVisibility() != android.view.View.GONE) {
            cap.setVisibility(android.view.View.GONE);
            if (cap.getParent() instanceof android.view.View) ((android.view.View) cap.getParent()).requestLayout();
        }
    }

    // ---- Klima paneli: launcher "alttan şu kadar piksel kapalı" der, Navit aracı görünür alana yerleştirir
    private static Object gfx;
    private static volatile int want;
    private static boolean padReg;

    /** Navit'in kendi alt boşluğuna launcher'ın istediğini ekler (adjustSystemBarsTintingViews içinden). */
    public static int bottom(int own) {
        return Math.max(own, want);
    }

    /** NavitGraphics hazır olunca çağrılır: yayını dinlemeye başla, launcher'dan güncel değeri iste. */
    public static void gfx(Object g) {
        gfx = g;
        try {
            if (ctx == null) {
                ctx = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            }
            if (ctx == null) return;
            if (!padReg) {
                padReg = true;
                android.content.BroadcastReceiver r = new android.content.BroadcastReceiver() {
                    @Override
                    public void onReceive(Context c, Intent i) {
                        pad(i.getIntExtra("b", 0));
                    }
                };
                android.content.IntentFilter f = new android.content.IntentFilter("tr.rx300.NAVIT_PAD");
                reg(ctx, r, f);
            }
            Intent q = new Intent("tr.rx300.NAVIT_READY");
            q.setPackage("tr.rx300.launcher");
            ctx.sendBroadcast(q);
        } catch (Throwable ignored) {
        }
    }

    static void pad(int b) {
        if (b < 0) b = 0;
        if (b == want) return;
        want = b;
        Object g = gfx;
        if (g == null) return;
        try {
            Class<?> k = g.getClass();
            java.lang.reflect.Method m = k.getDeclaredMethod("adjustSystemBarsTintingViews");
            m.setAccessible(true);
            m.invoke(g);
            // OSD (hız, varış çubuğu) yerleşimini yeni boşlukla yeniden hesaplat: aynı boyutla "boyut değişti" de
            java.lang.reflect.Field fw = k.getDeclaredField("mBitmapWidth"), fh = k.getDeclaredField("mBitmapHeight"),
                    fid = k.getDeclaredField("mSizeChangedCallbackID");
            fw.setAccessible(true);
            fh.setAccessible(true);
            fid.setAccessible(true);
            int w = fw.getInt(g), h = fh.getInt(g);
            if (w > 0 && h > 0) {
                java.lang.reflect.Method sc = k.getDeclaredMethod("sizeChangedCallback", long.class, int.class, int.class);
                sc.setAccessible(true);
                sc.invoke(g, fid.getLong(g), w, h);
            }
        } catch (Throwable ignored) {
        }
    }
}
