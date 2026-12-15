package tr.rx300.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.SystemClock;
import android.widget.Toast;

/**
 * Klimayı hedef değere adım adım götürür (sıcaklık, fan, hava yönü, AÇ).
 * Son bilinen durumu tutar; komutlar {@link Climate} üzerinden CAN'e gider.
 * (Eskiden görünmeyen büyük klima panelinin içindeydi; v134'te ayrıldı.)
 */
final class ClimateCtl {
    private final Context ctx;
    private final Handler h = new Handler();
    private Climate climate;
    private Climate.State st;

    ClimateCtl(Context c) {
        ctx = c;
    }

    void setClimate(Climate c) {
        climate = c;
    }

    void update(Climate.State s) {
        st = s;
    }

    private void send(int k) {
        if (climate == null || !climate.send(k, 0)) {
            UfukToast.makeText(ctx, "Komut gitmedi: " + (climate == null ? "klima yok" : climate.lastError), Toast.LENGTH_LONG).show();
        }
    }

    void tempTo(final boolean left, final float target) {
        ensureMinFan(2);
        final Object tok = left ? "L" : "R";
        h.removeCallbacksAndMessages(tok);
        h.postAtTime(new Runnable() {
            int guard;

            @Override
            public void run() {
                if (st == null || ++guard > 40) return;
                int raw = left ? st.tempL : st.tempR;
                if (raw <= 0 || raw >= 0xFE) return;
                int want = Math.round(target * 2);
                if (raw == want) return;
                send(left ? (raw < want ? Climate.L_UP : Climate.L_DOWN) : (raw < want ? Climate.R_UP : Climate.R_DOWN));
                h.postAtTime(this, tok, SystemClock.uptimeMillis() + 320);
            }
        }, tok, SystemClock.uptimeMillis());
    }

    void fanTo(final int target) {
        final Object tok = "F";
        h.removeCallbacksAndMessages(tok);
        h.postAtTime(new Runnable() {
            int guard;

            @Override
            public void run() {
                if (st == null || ++guard > 12) return;
                int cur = st.power ? st.fan : 0;
                if (cur == target) return;
                send(cur < target ? Climate.FAN_UP : Climate.FAN_DOWN);
                h.postAtTime(this, tok, SystemClock.uptimeMillis() + 400);
            }
        }, tok, SystemClock.uptimeMillis());
    }

    static int modeIndex(Climate.State s) {
        if (s == null || !s.valid) return -1;
        if (s.modeFace && s.modeFeet) return 1;
        if (s.modeFace) return 0;
        if (s.modeFeet && s.modeUp) return 3;
        if (s.modeFeet) return 2;
        return -1;
    }

    /**
     * Hava yönünü seç: 0 YÜZ, 1 YÜZ+AYAK, 2 AYAK, 3 AYAK+CAM.
     * Doğrudan yön komutu gönderilir (MODE tuşunu art arda basmak bu araçta klimayı kapatıyordu).
     * 1,5 sn sonra yön tutmadıysa bir kez daha denenir.
     */
    void modeTo(final int target) {
        final int[] cmd = {Climate.M_FACE, Climate.M_FACE_FEET, Climate.M_FEET, Climate.M_FEET_DEF};
        if (target < 0 || target > 3) return;
        final Object tok = "M";
        h.removeCallbacksAndMessages(tok);
        send(cmd[target]);
        h.postAtTime(new Runnable() {
            @Override
            public void run() {
                if (st != null && st.power && modeIndex(st) != target) send(cmd[target]);
            }
        }, tok, SystemClock.uptimeMillis() + 1500);
    }

    /** Klima kapaliysa veya fan minFan altindaysa fan'i en az minFan yapar. */
    void ensureMinFan(final int minFan) {
        if (st != null && st.power && st.fan >= minFan) return;
        final Object tok = "MINF";
        h.removeCallbacksAndMessages(tok);
        h.postAtTime(new Runnable() {
            @Override
            public void run() {
                if (st == null || !st.power || st.fan < minFan) fanTo(minFan);
            }
        }, tok, SystemClock.uptimeMillis() + 900);
    }

    /** Klimayı aç: AUTO, ardından fan en az 2. */
    void powerOnFan2() {
        send(Climate.AUTO);
        final Object tok = "P";
        h.removeCallbacksAndMessages(tok);
        h.postAtTime(new Runnable() {
            @Override
            public void run() {
                if (st == null || !st.power || st.fan < 2) fanTo(2);
            }
        }, tok, SystemClock.uptimeMillis() + 1200);
    }
}
