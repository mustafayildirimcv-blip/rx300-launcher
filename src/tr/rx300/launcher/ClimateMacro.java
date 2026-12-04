package tr.rx300.launcher;

import android.os.Handler;
import android.os.Looper;

/**
 * Tek dokunuşla cam modları. Klimanın anlık durumuna bakıp hedefe ulaşana kadar
 * ünitenin kendi düğme komutlarını tek tek gönderir.
 */
final class ClimateMacro {

    interface Progress {
        void onStatus(String text, boolean done);
    }

    static final class Target {
        final String name;
        final boolean front, rear, ac, recirc;
        final int fan;      // hedef fan kademesi
        final int temp;     // ham değer (°C*2)

        Target(String name, boolean front, boolean rear, boolean ac, boolean recirc, int fan, int temp) {
            this.name = name;
            this.front = front;
            this.rear = rear;
            this.ac = ac;
            this.recirc = recirc;
            this.fan = fan;
            this.temp = temp;
        }
    }

    /** İçerisi buğulanınca: ön cama kuru, ılık dış hava. */
    static final Target DEFOG = new Target("Buğu giderici", true, false, true, false, 4, 50);   // 25 °C
    /** Camlar donmuşken: ön + arka cam, en yüksek fan, sıcak, kuru dış hava. */
    static final Target DEFROST = new Target("Buz çözücü", true, true, true, false, 5, 58);     // 29 °C

    /** Her şeyi kapat: arka cam ısıtıcı, ön cam, klima. */
    static final Target ALL_OFF = new Target("Klima", false, false, false, false, 0, 0);

    boolean busy() {
        return target != null;
    }

    private final Climate climate;
    private final Handler h = new Handler(Looper.getMainLooper());
    private Target target;
    private Progress progress;
    private int steps;
    private long lastSendTime;

    ClimateMacro(Climate c) {
        climate = c;
    }

    void run(Target t, Progress p) {
        target = t;
        progress = p;
        steps = 0;
        h.removeCallbacks(tick);
        p.onStatus(t.name + " ayarlanıyor…", false);
        h.post(tick);
    }

    void cancel() {
        h.removeCallbacks(tick);
        target = null;
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Target t = target;
            if (t == null) return;
            Climate.State s = climate.last;
            if (s == null || !s.valid) {
                finish("Klima verisi yok");
                return;
            }
            if (++steps > (t == ALL_OFF ? 8 : 60)) {
                finish(t.name + " kısmen ayarlandı");
                return;
            }
            int cmd = next(t, s);
            if (cmd < 0) {
                finish(t == ALL_OFF ? "Klima kapalı" : t.name + " açık");
                return;
            }
            climate.send(cmd, 0);
            // Güç ve cam düğmelerinden sonra ünitenin yeni durumu bildirmesini bekle
            boolean slow = cmd == Climate.POWER || cmd == Climate.FRONT_DEFOG || cmd == Climate.REAR_DEFOG || cmd == Climate.AC || cmd == Climate.RECIRC;
            h.postDelayed(this, slow ? 900 : 350);
        }
    };

    private void finish(String msg) {
        target = null;
        if (progress != null) progress.onStatus(msg, true);
    }

    /** Hedefe giden bir sonraki düğme; hedefteyse -1. */
    private static int next(Target t, Climate.State s) {
        if (t == ALL_OFF) {
            if (s.rearDefog) return Climate.REAR_DEFOG;
            if (s.frontDefog) return Climate.FRONT_DEFOG;
            if (s.power) return Climate.POWER;
            return -1;
        }
        if (t.front && !s.frontDefog) return Climate.FRONT_DEFOG;
        if (!s.power) return Climate.FRONT_DEFOG;
        if (t.rear && !s.rearDefog) return Climate.REAR_DEFOG;
        if (t.ac != s.ac) return Climate.AC;
        if (t.recirc != s.recirc) return Climate.RECIRC;
        if (s.fan < t.fan) return Climate.FAN_UP;
        int l = s.tempL, r = s.tempR;
        if (l >= 0 && l != 0xFE && l != 0xFF && l < t.temp) return Climate.L_UP;
        if (s.dual && r >= 0 && r != 0xFE && r != 0xFF && r < t.temp) return Climate.R_UP;
        if (l == 0) return Climate.L_UP;   // LO
        return -1;
    }
}
