package tr.rx300.launcher;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

/** Gösterilmiş bir AlertDialog'u Ufuk görünümüne çevirir: yuvarlak panel, Inter, palet renkleri. */
final class UfukDialog {
    private UfukDialog() {
    }

    static AlertDialog style(AlertDialog d) {
        try {
            Ufuk.Pal pl = Ufuk.pal(d.getContext());
            float dp = d.getContext().getResources().getDisplayMetrics().density;
            GradientDrawable g = new GradientDrawable();
            g.setColor(pl.dark ? 0xFF0B111B : 0xFFFBFCFE);
            g.setCornerRadius(26 * dp);
            g.setStroke(Math.max(1, Math.round(1.2f * dp)), Ufuk.alpha(pl.acc, 0x66));
            if (d.getWindow() != null) {
                d.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(g, Math.round(16 * dp)));
                d.getWindow().setDimAmount(pl.dark ? 0.6f : 0.35f);
            }
            int titleId = d.getContext().getResources().getIdentifier("alertTitle", "id", "android");
            TextView title = titleId == 0 ? null : (TextView) d.findViewById(titleId);
            if (title != null) {
                title.setTextColor(pl.txt);
                title.setTypeface(UfukFont.semi());
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            }
            TextView msg = (TextView) d.findViewById(android.R.id.message);
            if (msg != null) {
                msg.setTextColor(pl.dim);
                msg.setTypeface(UfukFont.reg());
                msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
                msg.setLineSpacing(0, 1.15f);
            }
            for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
                Button b = d.getButton(which);
                if (b == null) continue;
                b.setTextColor(which == AlertDialog.BUTTON_POSITIVE ? pl.acc : pl.dim);
                b.setTypeface(which == AlertDialog.BUTTON_POSITIVE ? UfukFont.semi() : UfukFont.med());
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
                b.setAllCaps(false);
            }
            View content = d.getWindow() == null ? null : d.getWindow().getDecorView();
            if (content != null) edits(content, pl);
        } catch (Throwable t) {
            RxLog.w(t);
        }
        return d;
    }

    private static void edits(View v, Ufuk.Pal pl) {
        if (v instanceof EditText) {
            EditText e = (EditText) v;
            e.setTextColor(pl.txt);
            e.setHintTextColor(Ufuk.alpha(pl.dim, 0xAA));
            e.setTypeface(UfukFont.reg());
            e.setBackgroundTintList(ColorStateList.valueOf(pl.acc));
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) edits(g.getChildAt(i), pl);
        }
    }
}
