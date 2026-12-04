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

/** Haritanın sol altındaki genişlet / daralt düğmesi. */
final class ExpandBtn extends View {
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
