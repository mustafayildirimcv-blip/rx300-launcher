package tr.rx300.launcher;

import android.os.SystemClock;
import android.util.Log;

/** Süre ölçümü: `adb logcat -d -s RXPERF` ile okunur. */
final class Perf {
    private static long start;

    private Perf() {
    }

    /** Uygulama açılışının başlangıcı (MainActivity.onCreate). */
    static void start() {
        if (start == 0) start = SystemClock.uptimeMillis();
    }

    static long now() {
        return SystemClock.uptimeMillis();
    }

    /** t0'dan bu yana geçen süre ve açılıştan bu yana geçen süre. */
    static void mark(String what, long t0) {
        long t = SystemClock.uptimeMillis();
        Log.i("RXPERF", what + ": " + (t - t0) + " ms" + (start > 0 ? "  (açılıştan " + (t - start) + " ms)" : ""));
        PerfMonitor pm = PerfMonitor.peek();
        if (pm != null) pm.mark(what, t - t0);
    }
}
