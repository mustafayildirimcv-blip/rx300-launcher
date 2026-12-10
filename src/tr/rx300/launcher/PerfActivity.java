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
import android.os.Handler;
import android.os.Looper;
import java.util.List;

/** Performans sayfası: kontrol listesine göre anlık ölçümler. Uygulamalar ekranından açılır. */
public class PerfActivity extends Activity {
    private PerfMonitor pm;
    private List<PerfReport.Line> lines;
    private View view;
    private float scroll, downY, downScroll;
    private boolean dragged;
    private final Handler audioTestHandler = new Handler(Looper.getMainLooper());
    private int testRun, testPlayed, testErrors;
    private boolean testing;
    private static final int TEST_COUNT = 12;
    private final RectF bAudioMode = new RectF();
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
            final CanvasButtons buttons = new CanvasButtons(this, 2) {
                @Override String label(int id) {
                    if (id == 1) return "Raporu kaydet";
                    return testing ? "Testi durdur" : "Ses testi ×12";
                }

                @Override android.graphics.Rect bounds(int id) {
                    android.graphics.Rect rect = new android.graphics.Rect();
                    (id == 1 ? bSave : bTest).roundOut(rect);
                    return rect;
                }

                @Override void click(int id) {
                    RectF target = id == 1 ? bSave : bTest;
                    tap(target.centerX(), target.centerY());
                }
            };

            @Override public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() {
                return buttons;
            }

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
                bx = button(c, p, k, bx, testing ? "Testi durdur" : "Ses testi ×12", bTest);
                boolean media = getSharedPreferences("rx", 0).getBoolean(Speech.MEDIA_OUTPUT, false);
                bx = button(c, p, k, bx, media ? "Ses: Medya" : "Ses: Navigasyon", bAudioMode);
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
        setContentView(LeftBar.wrap(this, view, -1));
    }

    private float maxScroll;

    private void tap(float x, float y) {
        if (bBack.contains(x, y)) finish();
        else if (bSave.contains(x, y)) save();
        else if (bTest.contains(x, y)) {
            if (testing) stopAudioTest("elle durduruldu");
            else {
                BtSource.watch(this);
                testing = true;
                testPlayed = testErrors = 0;
                BtSource.record(this, "12 adımlı ses testi başladı");
                testStep(++testRun, 1);
            }
        } else if (bAudioMode.contains(x, y) && !testing) {
            boolean media = !getSharedPreferences("rx", 0).getBoolean(Speech.MEDIA_OUTPUT, false);
            getSharedPreferences("rx", 0).edit().putBoolean(Speech.MEDIA_OUTPUT, media).apply();
            BtSource.record(this, "ses yönü seçildi: " + (media ? "medya" : "navigasyon"));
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

    private void testStep(final int run, final int step) {
        if (!testing || run != testRun) return;
        boolean nav = step % 2 == 0;
        String phrase = nav ? "Rota testi " + step + ". İki yüz metre sonra sağa dönün."
                : "Komut cevabı testi " + step + ". Tamam.";
        Speech.get(this).say(phrase, nav, new Speech.Done() {
            @Override public void run(boolean completed) {
                if (!testing || run != testRun) return;
                if (completed) ++testPlayed;
                else ++testErrors;
                if (step == TEST_COUNT) {
                    stopAudioTest("tamamlandı");
                } else {
                    audioTestHandler.postDelayed(new Runnable() {
                        @Override public void run() {
                            testStep(run, step + 1);
                        }
                    }, 5000);
                }
            }
        });
    }

    private void stopAudioTest(String reason) {
        if (!testing) return;
        testing = false;
        audioTestHandler.removeCallbacksAndMessages(null);
        BtSource.record(this, "ses testi " + reason + " · oynatıcı tamamladı " + testPlayed + " · hata " + testErrors);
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
        stopAudioTest("ekrandan çıkıldı");
        view.removeCallbacks(tick);
    }
}
