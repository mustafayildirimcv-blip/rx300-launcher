package tr.rx300.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/**
 * Android'in gri Toast'u yerine Ufuk bildirimi. Toast ile aynı çağrı biçimi:
 * {@code UfukToast.makeText(ctx, "metin", Toast.LENGTH_SHORT).show()}.
 * Ana ekranda ufuk çizgisinin altındaki şeritte, diğer sayfalarda altta yüzen bir hap olarak görünür.
 */
final class UfukToast {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<View> current;

    private final Context ctx;
    private final CharSequence text;
    private final int dur;

    private UfukToast(Context c, CharSequence t, int d) {
        ctx = c;
        text = t;
        dur = d;
    }

    static UfukToast makeText(Context c, CharSequence t, int d) {
        return new UfukToast(c, t == null ? "" : t, d);
    }

    void show() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    show();
                }
            });
            return;
        }
        long ms = dur == android.widget.Toast.LENGTH_LONG ? 3800 : 2400;
        Activity a = activity(ctx);
        if (a == null || a.isFinishing()) a = UfukWindow.top();
        if (a == null || a.isFinishing()) {           // ekranda Ufuk yok: Android'in kendisine bırak
            android.widget.Toast.makeText(ctx.getApplicationContext(), text, dur).show();
            return;
        }
        if (a instanceof MainActivity) {
            UfukHome h = ((MainActivity) a).ufukHome;
            if (h != null && h.isShown() && h.onHomePage() && UfukWindow.top() == a) {
                h.note(Lang.t("BİLGİ", "INFO"), text.toString(), ms);
                return;
            }
        }
        pill(a, ms);
    }

    private static Activity activity(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    private void pill(Activity a, long ms) {
        View old = current == null ? null : current.get();
        if (old != null && old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);
        Ufuk.Pal pl = Ufuk.pal(a);
        float d = a.getResources().getDisplayMetrics().density;
        TextView t = new TextView(a);
        t.setText(text);
        t.setTextColor(pl.txt);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        t.setTypeface(UfukFont.med());
        t.setMaxLines(3);
        t.setGravity(Gravity.CENTER);
        t.setMaxWidth(Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.7f));
        t.setPadding(Math.round(26 * d), Math.round(13 * d), Math.round(26 * d), Math.round(14 * d));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Ufuk.alpha(pl.dark ? pl.ground : 0xFFFFFFFF, 0xF0));
        g.setCornerRadius(28 * d);
        g.setStroke(Math.max(1, Math.round(1.2f * d)), Ufuk.alpha(pl.acc, 0x99));
        t.setBackground(g);
        t.setElevation(10 * d);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Math.round(54 * d);
        ViewGroup root = (ViewGroup) a.getWindow().getDecorView();
        root.addView(t, lp);
        current = new WeakReference<View>(t);
        t.setAlpha(0f);
        t.setTranslationY(10 * d);
        t.animate().alpha(1f).translationY(0).setDuration(220)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        final View tv = t;
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                tv.animate().alpha(0f).setDuration(260).withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (tv.getParent() instanceof ViewGroup) ((ViewGroup) tv.getParent()).removeView(tv);
                    }
                }).start();
            }
        }, ms);
    }
}
