package tr.rx300.launcher;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;
import java.util.List;

/** Performans sayfası: kontrol listesine göre anlık ölçümler. Uygulamalar ekranından açılır. */
public class PerfActivity extends Activity {
    private PerfMonitor pm;
    private List<PerfReport.Line> lines;
    private View view;
    private float scroll, downY, downScroll;
    private boolean dragged;
    private final RectF bBack = new RectF(), bSave = new RectF(), bStrict = new RectF(), bClear = new RectF(), bTest = new RectF();

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            lines = PerfReport.build(pm, PerfActivity.this);
            view.invalidate();
            view.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.apply(this);
        getWindow().setStatusBarColor(0xFF0E1116);
        getWindow().setNavigationBarColor(0xFF0E1116);
        pm = PerfMonitor.get(this);
        view = new View(this) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);

            @Override
            protected void onDraw(Canvas c) {
                float k = Math.min(getWidth() / 1280f, getHeight() / 720f);
                c.drawColor(0xFF0E1116);
                // satırlar
                float y = 110 * k - scroll;
                float x0 = 40 * k;
                if (lines != null) for (PerfReport.Line l : lines) {
                    if (l.head) y += 14 * k;
                    float ts = (l.head ? 22 : 18) * k;
                    if (y > 80 * k && y < getHeight() + ts) {
                        p.setTypeface(l.head ? med : Typeface.DEFAULT);
                        p.setTextSize(ts);
                        p.setColor(l.color);
                        if (!l.head && (l.color == PerfReport.OK || l.color == PerfReport.WARN || l.color == PerfReport.BAD)) {
                            c.drawCircle(x0 + 6 * k, y - 6 * k, 5 * k, p);
                            p.setColor(0xFFE5E7EB);
                            c.drawText(l.text, x0 + 22 * k, y, p);
                        } else c.drawText(l.text, x0, y, p);
                    }
                    y += (l.head ? 34 : 28) * k;
                }
                maxScroll = Math.max(0, y + scroll - getHeight() + 30 * k);
                // üst şerit
                p.setColor(0xFF0E1116);
                c.drawRect(0, 0, getWidth(), 82 * k, p);
                p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
                p.setTextSize(24 * k);
                p.setColor(0xFFE5E7EB);
                c.drawText("‹  Performans", 32 * k, 50 * k, p);
                bBack.set(0, 0, 260 * k, 80 * k);
                boolean strict = getSharedPreferences("rx", 0).getBoolean("strict", false);
                float bx = getWidth() - 30 * k;
                bx = button(c, p, k, bx, "Raporu kaydet", bSave);
                bx = button(c, p, k, bx, "Ses testi", bTest);
                bx = button(c, p, k, bx, "Ana thread denetimi: " + (strict ? "AÇIK" : "KAPALI"), bStrict);
                button(c, p, k, bx, "Çökme kaydını sil", bClear);
            }

            private float button(Canvas c, Paint p, float k, float right, String s, RectF r) {
                p.setTypeface(med);
                p.setTextSize(16 * k);
                float w = p.measureText(s) + 32 * k;
                r.set(right - w, 24 * k, right, 64 * k);
                p.setColor(0x22FFFFFF);
                c.drawRoundRect(r, 20 * k, 20 * k, p);
                p.setColor(0xFFE5E7EB);
                c.drawText(s, r.left + 16 * k, r.centerY() + 6 * k, p);
                return r.left - 12 * k;
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downY = e.getY();
                        downScroll = scroll;
                        dragged = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getY() - downY) > 12) dragged = true;
                        scroll = Math.max(0, Math.min(maxScroll, downScroll - (e.getY() - downY)));
                        invalidate();
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!dragged) tap(e.getX(), e.getY());
                        return true;
                }
                return true;
            }
        };
        setContentView(view);
    }

    private float maxScroll;

    private void tap(float x, float y) {
        if (bBack.contains(x, y)) finish();
        else if (bSave.contains(x, y)) save();
        else if (bTest.contains(x, y)) {
            Speech.get(this).say("Ses testi. Bir, iki, üç.", false, true, new Speech.Done() {
                @Override
                public void run() {
                    view.invalidate();
                }
            });
            view.postDelayed(new Runnable() {
                @Override
                public void run() {
                    view.invalidate();
                }
            }, 1500);
        }
        else if (bStrict.contains(x, y)) {
            boolean on = !getSharedPreferences("rx", 0).getBoolean("strict", false);
            getSharedPreferences("rx", 0).edit().putBoolean("strict", on).apply();
            if (on) pm.strictOn();
            else pm.strictOff();
            Toast.makeText(this, on ? "Denetim açık: uygulamayı normal kullan, sonra buraya bak" : "Denetim kapalı", Toast.LENGTH_SHORT).show();
        } else if (bClear.contains(x, y)) {
            pm.clearCrashes();
            Toast.makeText(this, "Çökme kaydı silindi", Toast.LENGTH_SHORT).show();
        }
        view.invalidate();
    }

    /** Raporu ünitedeki dosyaya yaz: adb pull ile alınır. */
    private void save() {
        final String txt = PerfReport.text(PerfReport.build(pm, this));
        pm.h.post(new Runnable() {
            @Override
            public void run() {
                java.io.File dir = getExternalFilesDir(null);
                final java.io.File f = new java.io.File(dir, "perf_rapor.txt");
                boolean ok;
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
                    o.write(txt.getBytes("UTF-8"));
                    ok = true;
                } catch (Throwable t) {
                    ok = false;
                }
                final boolean fine = ok;
                view.post(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(PerfActivity.this, fine ? "Kaydedildi: " + f.getPath() : "Kaydedilemedi", Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        pm.sampleNow();
        view.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.removeCallbacks(tick);
    }
}
