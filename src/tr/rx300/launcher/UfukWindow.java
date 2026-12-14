package tr.rx300.launcher;

import android.app.Activity;
import android.app.Application;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.AbsListView;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/**
 * Bütün sayfalara Ufuk görünümünü uygular; Android'in izlerini siler:
 * pencere zemini paletten (geçişte gri parlama yok), listelerde kenar parlaması ve kaydırma çubuğu yok,
 * yazı tipi belirtilmemiş metinlerde Inter, sayılarda eşit genişlik. En üstteki sayfayı da bilir (UfukToast için).
 */
final class UfukWindow implements Application.ActivityLifecycleCallbacks {
    private static boolean installed;
    private static WeakReference<Activity> top;
    private static final WeakHashMap<View, Boolean> done = new WeakHashMap<>();
    private static final WeakHashMap<Activity, Boolean> watched = new WeakHashMap<>();

    static void install(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new UfukWindow());
    }

    static Activity top() {
        return top == null ? null : top.get();
    }

    @Override
    public void onActivityCreated(Activity a, Bundle b) {
        try {
            Ufuk.Pal pl = Ufuk.pal(a);
            a.getWindow().setBackgroundDrawable(new ColorDrawable(pl.dark ? 0xFF03060B : 0xFFEEF2F6));
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    @Override
    public void onActivityResumed(final Activity a) {
        top = new WeakReference<>(a);
        final View decor = a.getWindow().getDecorView();
        polish(decor);
        if (!watched.containsKey(a)) {               // sonradan eklenen liste satırları için
            watched.put(a, true);
            decor.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override
                public void onGlobalLayout() {
                    polish(decor);
                }
            });
        }
    }

    @Override
    public void onActivityPaused(Activity a) {
    }

    @Override
    public void onActivityStarted(Activity a) {
    }

    @Override
    public void onActivityStopped(Activity a) {
    }

    @Override
    public void onActivitySaveInstanceState(Activity a, Bundle b) {
    }

    @Override
    public void onActivityDestroyed(Activity a) {
        if (top() == a) top = null;
        watched.remove(a);
    }

    private static void polish(View v) {
        if (v instanceof ViewGroup) {
            if (!done.containsKey(v)) {
                done.put(v, true);
                if (v instanceof ScrollView || v instanceof HorizontalScrollView || v instanceof AbsListView) {
                    v.setOverScrollMode(View.OVER_SCROLL_NEVER);
                    v.setVerticalScrollBarEnabled(false);
                    v.setHorizontalScrollBarEnabled(false);
                }
            }
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) polish(g.getChildAt(i));
        } else if (v instanceof TextView && !done.containsKey(v)) {
            done.put(v, true);
            TextView t = (TextView) v;
            Typeface tf = t.getTypeface();
            if (tf != Typeface.MONOSPACE && !UfukFont.isOurs(tf)) {
                int w = tf == null ? 400 : tf.getWeight();
                if (tf != null && tf.isBold() && w < 600) w = 600;
                t.setTypeface(w <= 250 ? UfukFont.thin() : w <= 350 ? UfukFont.light() : w < 480 ? UfukFont.reg()
                        : w < 580 ? UfukFont.med() : UfukFont.semi());
            }
            t.setFontFeatureSettings("tnum");
        }
    }
}
