package tr.rx300.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Ana ekranın solundaki sayfa (ana ekranda soldan sağa kaydırınca): hareketli klima.
 * Üstte açık olan yönlerden hava akışı (ClimateArt), altta klima paneli. Sağdan sola kaydırınca ana ekrana döner.
 * Durum, ana ekranın klima bağlantısından gelir (MainActivity.sharedClimate).
 */
public class ClimateActivity extends Activity {
    static ClimateActivity current;
    private Scene scene;
    private ClimateCtl ctl;
    private ClimateArt.Air air = new ClimateArt.Air();

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    static ClimateArt.Air from(Climate.State s) {
        ClimateArt.Air a = new ClimateArt.Air();
        if (s == null || !s.valid) return a;
        a.valid = true;
        a.on = s.power;
        a.auto = s.auto;
        a.ac = s.ac;
        a.recirc = s.recirc;
        a.face = s.modeFace;
        a.feet = s.modeFeet;
        a.up = s.modeUp;
        a.defog = s.frontDefog;
        a.rear = s.rearDefog;
        a.fan = Math.max(0, Math.min(Climate.FAN_MAX, s.fan));
        a.tL = ClimateArt.tempOf(s.tempL);
        a.tR = ClimateArt.tempOf(s.tempR);
        return a;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.apply(this);
        getWindow().setStatusBarColor(0xFF0D1626);
        getWindow().setNavigationBarColor(0xFF04060A);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF04060A);
        scene = new Scene(this);
        root.addView(scene, new FrameLayout.LayoutParams(-1, -1));
        FuelActivity.Dots dots = new FuelActivity.Dots(this, 4, 0);
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(dp(80), dp(20), android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
        dl.topMargin = dp(6);
        root.addView(dots, dl);
        // ekranda görünmeyen klima paneli: hava yönü ve fan adımlarını (modeTo / fanTo) o yürütür
        ctl = new ClimateCtl(this);
        ctl.setClimate(MainActivity.sharedClimate);
        if (Ufuk.enabled(this)) {
            // Ufuk tasarımı: araçlı klima sayfası
            ufuk = new UfukClimate(this, new UfukClimate.Act() {
                @Override public void send(int cmd) { ClimateActivity.this.send(cmd); }
                @Override public void mode(int i) { ctl.modeTo(i); }
                @Override public void fan(int n) { ctl.fanTo(n); }
                @Override public void power() { press(ClimateArt.B_POWER); }
                @Override public void back() { finish(); }
            });
            Ufuk.Pal pl = Ufuk.pal(this);
            getWindow().setStatusBarColor(pl.skyTop);
            getWindow().setNavigationBarColor(pl.dark ? pl.ground : pl.skyBot);
            setContentView(ufuk);
            return;
        }
        setContentView(LeftBar.wrap(this, root, -1));
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.apply(this);
        current = this;
        Climate c = MainActivity.sharedClimate;
        onClimate(c != null ? c.last : null);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (current == this) current = null;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (scene != null) scene.art.release();
    }

    private UfukClimate ufuk;

    void onClimate(Climate.State s) {
        st = s;
        air = from(s);
        ctl.update(s);
        scene.invalidate();
        if (ufuk != null) ufuk.set(s);
    }

    private Climate.State st;

    private void send(int cmd) {
        Climate cl = MainActivity.sharedClimate;
        if (cl == null || !cl.send(cmd, 0))
            android.widget.Toast.makeText(this, "Komut gitmedi", android.widget.Toast.LENGTH_SHORT).show();
    }

    /** Alt çubuktaki düğme. Sıcaklık ve fan basılı tutulunca tekrarlar. */
    private void press(int id) {
        switch (id) {
            case ClimateArt.B_POWER:
                if (st != null && st.power) send(Climate.POWER);
                else ctl.powerOnFan2();          // AÇ: fan 2 ile başlar
                break;
            case ClimateArt.B_LDN: send(Climate.L_DOWN); break;
            case ClimateArt.B_LUP: send(Climate.L_UP); break;
            case ClimateArt.B_RDN: send(Climate.R_DOWN); break;
            case ClimateArt.B_RUP: send(Climate.R_UP); break;
            case ClimateArt.B_M0: case ClimateArt.B_M1: case ClimateArt.B_M2: case ClimateArt.B_M3:
                ctl.modeTo(id - ClimateArt.B_M0); break;
            case ClimateArt.B_DEFOG: send(Climate.FRONT_DEFOG); break;
            case ClimateArt.B_REAR: send(Climate.REAR_DEFOG); break;
            case ClimateArt.B_FDN: send(Climate.FAN_DOWN); break;
            case ClimateArt.B_FUP: send(Climate.FAN_UP); break;
            case ClimateArt.B_AUTO: send(Climate.AUTO); break;
            case ClimateArt.B_AC: send(Climate.AC); break;
            case ClimateArt.B_REC: send(Climate.RECIRC); break;
        }
    }

    private static boolean repeats(int id) {
        return id == ClimateArt.B_LDN || id == ClimateArt.B_LUP || id == ClimateArt.B_RDN || id == ClimateArt.B_RUP
                || id == ClimateArt.B_FDN || id == ClimateArt.B_FUP;
    }

    /** Sahne: açıkken ~30 kare/sn canlandırılır, kapalıyken tek kare çizilir. */
    final class Scene extends View {
        final ClimateArt art = new ClimateArt();
        private final Runnable repeat = new Runnable() {
            @Override
            public void run() {
                if (art.down < 0) return;
                press(art.down);
                postDelayed(this, 350);
            }
        };

        Scene(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            art.draw(c, getWidth(), getHeight(), air, SystemClock.uptimeMillis());
            if (air.valid && (air.on || air.defog) && current == ClimateActivity.this) postInvalidateDelayed(33);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    for (int i = 0; i < art.hit.length; i++) {
                        android.graphics.RectF r = art.hit[i];
                        if (r.width() > 0 && x >= r.left - dp(4) && x <= r.right + dp(4) && y >= r.top - dp(8) && y <= r.bottom + dp(8)) {
                            art.down = i;
                            press(i);
                            if (repeats(i)) postDelayed(repeat, 600);
                            invalidate();
                            return true;
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (art.down >= 0) {
                        art.down = -1;
                        removeCallbacks(repeat);
                        invalidate();
                    }
                    return true;
            }
            return true;
        }
    }

    // ------------------------------------------------------------ kaydırma: sağdan sola → ana ekran
    private float swX, swY;
    private boolean swOk;

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                swX = e.getRawX();
                swY = e.getRawY();
                int[] xy = new int[2];
                if (ufuk != null) {
                    swOk = !ufuk.inControls(e.getY());
                    break;
                }
                scene.getLocationOnScreen(xy);
                swOk = swY < xy[1] + scene.art.barTop();   // alt çubuktaki düğmelerle karışmasın
                break;
            case MotionEvent.ACTION_UP:
                float dx = e.getRawX() - swX, dy = e.getRawY() - swY;
                if (swOk && dx < -dp(140) && Math.abs(dy) < Math.abs(dx) * 0.6f) {
                    swOk = false;
                    finish();
                    e.setAction(MotionEvent.ACTION_CANCEL);
                }
                break;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }
}
