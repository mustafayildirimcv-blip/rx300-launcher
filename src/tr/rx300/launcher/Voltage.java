package tr.rx300.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

/** Akü voltajını bulmaya çalışır. Makul aralıkta (8-17 V) bir değer bulamazsa NaN döner. */
final class Voltage {

    static String source = "";

    static float read(Context c) {
        // 1) Android'in pil bilgisi (bazı ünitelerde araç voltajı buraya yazılır)
        try {
            Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int mv = b.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
                float v = norm(mv);
                if (ok(v)) { source = "battery"; return v; }
            }
        } catch (Throwable ignored) { RxLog.w(ignored); }
        // 2) Sistem dosyaları
        File ps = new File("/sys/class/power_supply");
        File[] dirs = ps.listFiles();
        if (dirs != null) {
            String[] names = {"voltage_now", "batt_vol", "voltage_avg", "car_voltage", "acc_voltage"};
            for (File d : dirs) {
                for (String n : names) {
                    float v = norm(readNum(new File(d, n)));
                    if (ok(v)) { source = d.getName() + "/" + n; return v; }
                }
            }
        }
        source = "";
        return Float.NaN;
    }

    /** mV, µV veya V olarak gelen değeri volta çevirir. */
    private static float norm(long raw) {
        if (raw <= 0) return Float.NaN;
        if (raw > 1000000) return raw / 1000000f;
        if (raw > 1000) return raw / 1000f;
        if (raw > 100) return raw / 10f;   // ör. 126 -> 12.6
        return raw;
    }

    private static boolean ok(float v) {
        return !Float.isNaN(v) && v >= 8f && v <= 17f;
    }

    private static long readNum(File f) {
        if (!f.canRead()) return -1;
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String s = r.readLine();
            return s == null ? -1 : Long.parseLong(s.trim());
        } catch (Throwable t) {
            return -1;
        }
    }
}
