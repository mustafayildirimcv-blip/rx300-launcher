package tr.rx300.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * Ana ekranın solundaki sayfa (ana ekranda soldan sağa kaydırınca): hareketli klima.
 * Üstte açık olan yönlerden hava akışı (ClimateArt), altta klima paneli. Sağdan sola kaydırınca ana ekrana döner.
 * Durum, ana ekranın klima bağlantısından gelir (MainActivity.sharedClimate).
 */
public class ClimateActivity extends Activity {
    static ClimateActivity current;
    private Scene scene;
    private OemConsole oem;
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
        a.fan = Math.max(0, Math.min(OemConsole.FAN_MAX, s.fan));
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
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF04060A);
        FrameLayout top = new FrameLayout(this);
        scene = new Scene(this);
        top.addView(scene, new FrameLayout.LayoutParams(-1, -1));
        FuelActivity.Dots dots = new FuelActivity.Dots(this, 4, 0);
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(dp(80), dp(20), android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
        dl.bottomMargin = dp(6);
        top.addView(dots, dl);
        root.addView(top, new LinearLayout.LayoutParams(-1, 0, 1));
        oem = new OemConsole(this);
        oem.setClimate(MainActivity.sharedClimate);
        oem.roadInfo.setVisibility(View.INVISIBLE);
        oem.badge.setVisibility(View.INVISIBLE);
        root.addView(oem, new LinearLayout.LayoutParams(-1, dp(Dims.CLIMATE_H)));
        setContentView(root);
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

    void onClimate(Climate.State s) {
        air = from(s);
        oem.update(s);
        scene.invalidate();
    }

    /** Sahne: açıkken ~30 kare/sn canlandırılır, kapalıyken tek kare çizilir. */
    final class Scene extends View {
        private final ClimateArt art = new ClimateArt();

        Scene(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            art.draw(c, getWidth(), getHeight(), air, SystemClock.uptimeMillis());
            if (air.valid && air.on && current == ClimateActivity.this) postInvalidateDelayed(33);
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
                oem.getLocationOnScreen(xy);
                swOk = swY < xy[1];            // panel kaydırıcılarıyla karışmasın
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
